package jakarta.ecofarm_backend.modules.batch.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@ToString
public class UpdateBatchRequest {

    @Positive(message = "Invalid start date")
    private Long startDate;

    @Positive(message = "Invalid expected harvest date")
    private Long expectedHarvestDate;

    @Positive(message = "Invalid actual harvest date")
    private Long actualHarvestDate;

    @Positive(message = "Số lượng trồng phải là số nguyên dương")
    private Integer quantityPlanted;

    private String notes;

    @PositiveOrZero
    private Long version;
}
