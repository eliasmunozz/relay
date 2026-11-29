package cl.relay.schedule;

public class ScheduleNotFoundException extends RuntimeException {

    public ScheduleNotFoundException() {
        super("Not found");
    }
}
