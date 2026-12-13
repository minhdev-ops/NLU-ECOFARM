package jakarta.ecofarm_backend.modules.batch.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@ToString
public class CreateBatchRequest {

    @NotNull(message = "Nhà màng không được trống")
    @Positive(message = "Invalid greenhouse id")
    private Long greenhouseId;

    @NotNull(message = "Giống không được trống")
    @Positive(message = "Invalid variety id")
    private Long varietyId;

    @NotNull(message = "Ngày bắt đầu không được trống")
    @Positive(message = "Invalid start date")
    private Long startDate;

    @Positive(message = "Invalid expected harvest date")
    private Long expectedHarvestDate;

    @Positive(message = "Số lượng trồng phải là số nguyên dương")
    private Integer quantityPlanted;

    private String notes;
}
