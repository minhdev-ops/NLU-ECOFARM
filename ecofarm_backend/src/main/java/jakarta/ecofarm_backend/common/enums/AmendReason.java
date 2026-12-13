package jakarta.ecofarm_backend.common.enums;

public enum AmendReason {
    TASK_COMPLETED,
    TASK_NOT_COMPLETED,
    POOR_QUALITY,
    WRONG_QUANTITY,
    WRONG_BED,
    WRONG_TIME,
    OTHER;

    public boolean requiresNote() {
        return this == OTHER || this == TASK_NOT_COMPLETED || this == POOR_QUALITY;
    }

    public boolean reopensTask() {
        return this == TASK_NOT_COMPLETED || this == POOR_QUALITY;
    }
}
