package jakarta.ecofarm_backend.common.constant;

public final class ValidationConstants {

    public static final int CATALOG_CODE_MAX_LENGTH = 32;
    public static final int CATALOG_NAME_MAX_LENGTH = 128;
    public static final int MIN_POLLINATION_TO_HARVEST_DAYS = 1;
    public static final int MIN_ISOLATION_DAYS = 0;

    public static final String QC_MIN_BRIX = "0.0";
    public static final String QC_MAX_BRIX = "30.0";
    public static final String QC_MIN_WEIGHT = "0.1";
    public static final String QC_MAX_WEIGHT = "10.0";

    private ValidationConstants() {
    }
}
