package jakarta.ecofarm_backend.modules.shipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Getter
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class UpdateShipmentRequest {

    @NotBlank(message = "Điểm đến không được trống")
    @Size(max = 500, message = "Điểm đến tối đa 500 ký tự")
    private String destination;

    @Size(max = 255, message = "Đơn vị vận chuyển tối đa 255 ký tự")
    private String carrier;

    @Size(max = 255, message = "Mã vận đơn tối đa 255 ký tự")
    private String trackingNumber;

    @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
    private String notes;

    @PositiveOrZero(message = "version không hợp lệ")
    private Long version;
}
