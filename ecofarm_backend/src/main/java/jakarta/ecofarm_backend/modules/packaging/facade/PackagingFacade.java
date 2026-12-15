package jakarta.ecofarm_backend.modules.packaging.facade;

import jakarta.ecofarm_backend.common.dto.ActorContext;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateBatchRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.ExportedBatchCriteria;
import jakarta.ecofarm_backend.modules.packaging.dto.ExportedBatchResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.ExportQrLabelsRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ExtraQrRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ExtraQrResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.QrCodeListResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.QrExportHistoryResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.QrLabelResponse;

public interface PackagingFacade {

    BaseResponse<ActivateResponse> activateBatch(Long batchId, ActivateBatchRequest request, ActorContext actor);

    byte[] exportQrLabels(Long batchId, ExportQrLabelsRequest request, ActorContext actor);

    BaseResponse<ExtraQrResponse> generateExtraQrCodes(Long batchId, ExtraQrRequest request, ActorContext actor);

    BaseResponse<QrLabelResponse> previewQrLabel(Long batchId, Integer serial);

    BaseResponse<java.util.List<QrLabelResponse>> listQrLabels(Long batchId);

    BaseResponse<QrCodeListResponse> findQrCodesPage(Long batchId, int page, int size, String keyword);

    BaseResponse<CursorPageResponse<ExportedBatchResponse>> findExportedBatches(ExportedBatchCriteria criteria);

    BaseResponse<java.util.List<QrExportHistoryResponse>> findQrExportHistory(Long batchId);

    BaseResponse<ActivateResponse> activateBatchV2(Long batchId, ActivateBatchRequest request, ActorContext actor);

    BaseResponse<java.util.List<QrLabelResponse>> listQrLabelsV2(Long batchId);
}
