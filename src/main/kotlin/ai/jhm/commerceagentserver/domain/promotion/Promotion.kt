package ai.jhm.commerceagentserver.domain.promotion

import ai.jhm.commerceagentserver.domain.IdentityEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "promotion")
class Promotion(
    @Column(name = "campaign_code", nullable = false, length = 50, unique = true)
    val campaignCode: String,
    @Column(name = "promotion_name", nullable = false, length = 200)
    val promotionName: String,
    @Column(name = "starts_at", nullable = false)
    val startsAt: Instant,
    @Column(name = "ends_at", nullable = false)
    val endsAt: Instant,
) : IdentityEntity()
