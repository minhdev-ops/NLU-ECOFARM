package jakarta.ecofarm_backend.modules.batch.dto;

import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@ToString
public class TransitionBatchStatusRequest {

    @NotNull(message = "Sự kiện chuyển trạng thái không được trống")
    private BatchEvent event;

    @Size(max = 1000, message = "Ghi chú không quá 1000 ký tự")
    private String notes;
}
