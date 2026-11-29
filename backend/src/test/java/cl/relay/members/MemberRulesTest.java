package cl.relay.members;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MemberRulesTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();

    private static Actor member(Role role) {
        return new Actor(ORGANIZATION, UUID.randomUUID(), role);
    }

    @Test
    void ownerManagesAdminsAndAgentsButNotThemselves() {
        Actor owner = member(Role.OWNER);

        assertThat(MemberRules.canManage(owner, TARGET, Role.ADMIN)).isTrue();
        assertThat(MemberRules.canManage(owner, TARGET, Role.AGENT)).isTrue();
        assertThat(MemberRules.canManage(owner, owner.memberId(), Role.OWNER)).isFalse();
        assertThat(MemberRules.assignableRoles(owner, true)).containsExactlyInAnyOrder(Role.ADMIN, Role.AGENT);
    }

    @Test
    void adminManagesAgentsOnly() {
        Actor admin = member(Role.ADMIN);

        assertThat(MemberRules.canManage(admin, TARGET, Role.AGENT)).isTrue();
        assertThat(MemberRules.canManage(admin, TARGET, Role.ADMIN)).isFalse();
        assertThat(MemberRules.canManage(admin, TARGET, Role.OWNER)).isFalse();
        assertThat(MemberRules.canChangeRole(admin, TARGET, Role.AGENT, Role.ADMIN))
                .isFalse();
        assertThat(MemberRules.assignableRoles(admin, true)).containsExactly(Role.AGENT);
    }

    @Test
    void agentManagesNobody() {
        Actor agent = member(Role.AGENT);

        assertThat(MemberRules.canManage(agent, TARGET, Role.AGENT)).isFalse();
        assertThat(MemberRules.canSetPassword(agent, TARGET, Role.AGENT)).isFalse();
        assertThat(MemberRules.assignableRoles(agent, true)).isEmpty();
    }

    @Test
    void nobodyChangesTheOwnersRoleOrMakesASecondOwner() {
        Actor owner = member(Role.OWNER);
        Actor platform = Actor.platform(ORGANIZATION);

        assertThat(MemberRules.canChangeRole(owner, TARGET, Role.OWNER, Role.ADMIN))
                .isFalse();
        assertThat(MemberRules.canChangeRole(platform, TARGET, Role.AGENT, Role.OWNER))
                .isFalse();
        assertThat(MemberRules.canChangeRole(owner, TARGET, Role.AGENT, Role.ADMIN))
                .isTrue();
        assertThat(MemberRules.assignableRoles(platform, true)).doesNotContain(Role.OWNER);
        assertThat(MemberRules.assignableRoles(platform, false)).contains(Role.OWNER);
    }

    @Test
    void platformMaySetTheOwnersPasswordButNotDisableThem() {
        Actor platform = Actor.platform(ORGANIZATION);

        assertThat(MemberRules.canSetPassword(platform, TARGET, Role.OWNER)).isTrue();
        assertThat(MemberRules.canManage(platform, TARGET, Role.OWNER)).isFalse();
    }
}
