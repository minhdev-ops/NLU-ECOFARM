package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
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
@Table(name = "varieties", uniqueConstraints = @UniqueConstraint(name = "uk_varieties_code", columnNames = "code"))
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Variety extends BaseEntity {

    @Column(name = "code", unique = true, length = 32)
    private String code;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "days_pollination_to_harvest")
    private Integer daysPollinationToHarvest;

    @Column(name = "growth_cycle_days")
    private Integer growthCycleDays;

    @Column(name = "min_brix", precision = 5, scale = 2)
    private BigDecimal minBrix;

    @Column(name = "max_brix", precision = 5, scale = 2)
    private BigDecimal maxBrix;

    @Column(name = "min_weight", precision = 5, scale = 2)
    private BigDecimal minWeight;

    @Column(name = "max_weight", precision = 5, scale = 2)
    private BigDecimal maxWeight;

    @Column(name = "min_isolation_days")
    private Integer minIsolationDays;

    @Column(name = "tolerance_min_brix", precision = 5, scale = 2)
    private BigDecimal toleranceMinBrix;

    @Column(name = "tolerance_max_brix", precision = 5, scale = 2)
    private BigDecimal toleranceMaxBrix;

    @Column(name = "tolerance_min_weight", precision = 5, scale = 2)
    private BigDecimal toleranceMinWeight;

    @Column(name = "tolerance_max_weight", precision = 5, scale = 2)
    private BigDecimal toleranceMaxWeight;

    @Transient
    private Long batchCount;

    @JsonIgnore
    @OneToMany(mappedBy = "variety", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Batch> batches = new ArrayList<>();

    @Override
    public String toString() {
        return "Variety{id=" + getId() + ", name='" + name + "'}";
    }
}
