package jakarta.ecofarm_backend.modules.batch.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class HarvestRequest {

    @Positive(message = "Thời gian thu hoạch phải là số dương")
    private Long harvestedAt;

    @Positive(message = "Số lượng ước tính phải là số nguyên dương")
    private Integer estimatedQuantity;

    private String area;

    @JsonAlias("note")
    private String notes;
}
