package cl.relay.conversations;

import static org.assertj.core.api.Assertions.assertThat;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Membership;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import cl.relay.members.TeamScope;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelView;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Two members acting on the same conversation at the same moment, on the services directly. Each round starts a new
 * conversation and releases both members on it through a latch, so they really overlap. The database must end with
 * exactly one winner: the other gets a conflict (taking, reassigning, closing) or 404 (replying).
 */
@SpringBootTest
class ConversationActionsConcurrencyTest {

    private static final int ROUNDS = 10;
    private static final long WAIT_SECONDS = 30;

    @Autowired
    private ConversationActions actions;

    @Autowired
    private Inbox inbox;

    @Autowired
    private WidgetConversations widget;

    @Autowired
    private OrganizationService organizations;

    @Autowired
    private MemberAdministration administration;

    @Autowired
    private UserAccounts users;

    @Autowired
    private StructureAdministration structure;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void twoAgentsTakingTheSameWaitingConversationLeaveOneWinnerAndOneConflict() throws Exception {
        Setup setup = setup();
        for (int round = 0; round < ROUNDS; round++) {
            UUID conversation = setup.start();
            Membership first = setup.agent(0);
            Membership second = setup.agent(1);

            List<Outcome> outcomes = race(
                    () -> TenantContext.callAs(
                            setup.organization(), () -> actions.take(first, setup.agentScope(), conversation)),
                    () -> TenantContext.callAs(
                            setup.organization(), () -> actions.take(second, setup.agentScope(), conversation)));

            Membership winner = winner(outcomes, first, second);
            assertThat(outcomes.get(winner == first ? 1 : 0).error())
                    .as("round %s: the loser", round)
                    .isInstanceOf(ConversationTakenException.class);
            assertThat(setup.assigneeOf(conversation)).isEqualTo(winner.memberId());
            assertThat(setup.notes(conversation)).as("one note for one winner").hasSize(1);
        }
    }

    @Test
    void twoAgentsReplyingAtOnceLeaveOneReplyAndTheOtherIsNotFound() throws Exception {
        Setup setup = setup();
        for (int round = 0; round < ROUNDS; round++) {
            UUID conversation = setup.start();
            Membership first = setup.agent(0);
            Membership second = setup.agent(1);

            List<Outcome> outcomes = race(
                    () -> TenantContext.callAs(
                            setup.organization(),
                            () -> inbox.reply(first, setup.agentScope(), conversation, "Yo lo atiendo")),
                    () -> TenantContext.callAs(
                            setup.organization(),
                            () -> inbox.reply(second, setup.agentScope(), conversation, "Yo lo atiendo")));

            Membership winner = winner(outcomes, first, second);
            assertThat(outcomes.get(winner == first ? 1 : 0).error())
                    .as("round %s: the loser", round)
                    .isInstanceOf(ConversationNotFoundException.class);
            assertThat(setup.assigneeOf(conversation)).isEqualTo(winner.memberId());
            assertThat(setup.memberMessages(conversation))
                    .as("one reply posted")
                    .isEqualTo(1L);
            assertThat(setup.notes(conversation)).isEmpty();
        }
    }

    /** The assignee closes while an owner reassigns it: exactly one of the two changes lands. */
    @Test
    void closingAndReassigningAtOnceLeaveExactlyOneChange() throws Exception {
        Setup setup = setup();
        for (int round = 0; round < ROUNDS; round++) {
            UUID conversation = setup.start();
            Membership assignee = setup.agent(0);
            Membership owner = setup.owner();
            Membership target = setup.agent(1);
            TenantContext.callAs(setup.organization(), () -> actions.take(assignee, setup.agentScope(), conversation));

            List<Outcome> outcomes = race(
                    () -> TenantContext.callAs(
                            setup.organization(), () -> actions.close(assignee, setup.agentScope(), conversation)),
                    () -> TenantContext.callAs(
                            setup.organization(),
                            () -> actions.reassign(owner, setup.ownerScope(), conversation, target.memberId())));

            assertThat(outcomes.stream()
                            .filter(outcome -> outcome.error() == null)
                            .count())
                    .as("round %s: one change lands", round)
                    .isEqualTo(1);
            assertThat(setup.notes(conversation))
                    .as("the take and the change that landed")
                    .hasSize(2);
            ConversationStatusAndAssignee now = setup.statusOf(conversation);
            if (outcomes.get(0).error() == null) {
                assertThat(now.status()).isEqualTo("CLOSED");
                assertThat(now.assignee()).isEqualTo(assignee.memberId());
            } else {
                assertThat(now.status()).isEqualTo("ASSIGNED");
                assertThat(now.assignee()).isEqualTo(target.memberId());
            }
        }
    }

    private record ConversationStatusAndAssignee(
            String status, @Nullable UUID assignee) {}

    /** The member whose action has no error (exactly one must exist). */
    private static Membership winner(List<Outcome> outcomes, Membership first, Membership second) {
        assertThat(outcomes.stream().filter(outcome -> outcome.error() == null).count())
                .as("exactly one winner")
                .isEqualTo(1);
        return outcomes.get(0).error() == null ? first : second;
    }

    /** Runs both actions from two threads released by one latch; each result is a value or the error it threw. */
    private static List<Outcome> race(Callable<?> first, Callable<?> second) throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<?>> futures = List.of(
                    pool.submit(() -> {
                        go.await();
                        return first.call();
                    }),
                    pool.submit(() -> {
                        go.await();
                        return second.call();
                    }));
            go.countDown();
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<?> future : futures) {
                try {
                    outcomes.add(new Outcome(future.get(WAIT_SECONDS, TimeUnit.SECONDS), null));
                } catch (ExecutionException e) {
                    outcomes.add(new Outcome(null, e.getCause()));
                } catch (TimeoutException e) {
                    throw new AssertionError("A member's action did not finish", e);
                }
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private record Outcome(@Nullable Object value, @Nullable Throwable error) {}

    private Setup setup() throws Exception {
        ConversationFixtures fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, actor, company, "SAC");
        SiteView centro = fixtures.site(organization, actor, company, "Centro");
        ChannelView channel = fixtures.channel(organization, actor, centro.id(), List.of(sac));
        List<MemberView> agents =
                List.of(fixtures.member(organization, Role.AGENT), fixtures.member(organization, Role.AGENT));
        for (MemberView agent : agents) {
            fixtures.grant(organization, agent, sac, null);
        }
        return new Setup(organization, owner, agents, sac, channel);
    }

    /**
     * An organization with one site (Centro), one area (SAC), a channel offering it, an owner and two agents covering
     * the area on every site.
     */
    private final class Setup {

        private final UUID organization;
        private final MemberView owner;
        private final List<MemberView> agents;
        private final UUID sac;
        private final ChannelView channel;

        Setup(UUID organization, MemberView owner, List<MemberView> agents, UUID sac, ChannelView channel) {
            this.organization = organization;
            this.owner = owner;
            this.agents = agents;
            this.sac = sac;
            this.channel = channel;
        }

        UUID organization() {
            return organization;
        }

        Membership owner() {
            return new Membership(organization, "Org", owner.id(), Role.OWNER);
        }

        TeamScope ownerScope() {
            return new TeamScope(true, List.of());
        }

        Membership agent(int index) {
            return new Membership(organization, "Org", agents.get(index).id(), Role.AGENT);
        }

        TeamScope agentScope() {
            return new TeamScope(false, List.of(new TeamAccessEntry(sac, null)));
        }

        UUID start() {
            return widget.start(
                            channel.publicKey(),
                            null,
                            new WidgetConversations.StartRequest(sac, null, null, null, "Hola, necesito ayuda"))
                    .conversation()
                    .id();
        }

        UUID assigneeOf(UUID conversation) {
            return TenantContext.callAs(
                    organization,
                    () -> jdbc.sql("SELECT assigned_member_id FROM conversation WHERE id = ?")
                            .param(conversation)
                            .query((rs, row) -> rs.getObject("assigned_member_id", UUID.class))
                            .list()
                            .getFirst());
        }

        ConversationStatusAndAssignee statusOf(UUID conversation) {
            return TenantContext.callAs(
                    organization,
                    () -> jdbc.sql("SELECT status, assigned_member_id FROM conversation WHERE id = ?")
                            .param(conversation)
                            .query((rs, row) -> new ConversationStatusAndAssignee(
                                    rs.getString("status"), rs.getObject("assigned_member_id", UUID.class)))
                            .single());
        }

        /** System notes of the conversation, members' history. */
        List<String> notes(UUID conversation) {
            return TenantContext.callAs(
                    organization,
                    () -> jdbc.sql("SELECT body FROM message WHERE conversation_id = ? AND sender_type = 'SYSTEM'")
                            .param(conversation)
                            .query(String.class)
                            .list());
        }

        long memberMessages(UUID conversation) {
            return TenantContext.callAs(
                    organization,
                    () -> jdbc.sql("SELECT count(*) FROM message WHERE conversation_id = ? AND sender_type = 'MEMBER'")
                            .param(conversation)
                            .query(Long.class)
                            .single());
        }
    }
}
