package jakarta.ecofarm_backend.infrastructure.service;

import java.util.List;

public record DailyAnchorSummaryView(
        int batchesScanned,
        int batchesAnchored,
        int totalEventsAnchored,
        List<Long> snapshotIds,
        List<String> errors
) {}
