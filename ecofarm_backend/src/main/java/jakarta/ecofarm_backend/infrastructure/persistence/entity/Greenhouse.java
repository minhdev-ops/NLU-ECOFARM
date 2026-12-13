package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.GreenhouseStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "green_houses", uniqueConstraints = @UniqueConstraint(name = "uk_green_houses_code", columnNames = "code"))
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Greenhouse extends BaseEntity {

    @Column(name = "code", unique = true, length = 32)
    private String code;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "location", length = 500)
    private String location;

    @Column(name = "gps_lat", precision = 9, scale = 6)
    private BigDecimal gpsLat;

    @Column(name = "gps_lng", precision = 9, scale = 6)
    private BigDecimal gpsLng;

    @Column(name = "area_sqm", precision = 10, scale = 2)
    private BigDecimal areaSqm;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Setter(AccessLevel.NONE)
    private GreenhouseStatus status;

    @Transient
    private Long batchCount;

    @JsonIgnore
    @OneToMany(mappedBy = "greenhouse", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Batch> batches = new ArrayList<>();

    @JsonIgnore
    @OneToMany(mappedBy = "greenhouse", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Certificate> certificates = new ArrayList<>();

    public void applyStatus(GreenhouseStatus next) {
        this.status = next;
    }

    @Override
    public String toString() {
        return "Greenhouse{id=" + getId() + ", name='" + name + "', status=" + status + "}";
    }
}
