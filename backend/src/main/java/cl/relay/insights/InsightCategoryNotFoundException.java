package cl.relay.insights;

public class InsightCategoryNotFoundException extends RuntimeException {

    public InsightCategoryNotFoundException() {
        super("Insight category not found");
    }
}
