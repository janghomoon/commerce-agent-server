package ai.jhm.commerceagentserver.query

import ai.jhm.commerceagentserver.domain.catalog.ProductOption
import ai.jhm.commerceagentserver.domain.catalog.ProductOptionRepository
import ai.jhm.commerceagentserver.domain.catalog.ProductRepository
import ai.jhm.commerceagentserver.query.dto.ProductDto
import ai.jhm.commerceagentserver.query.dto.ProductOptionDto
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ProductQueryService(
    private val products: ProductRepository,
    private val options: ProductOptionRepository,
) {
    fun findProduct(productCode: String): ProductDto? =
        products.findByProductCode(productCode)?.run {
            ProductDto(this.productCode, productName, brand.brandCode, seller.sellerCode, price)
        }

    fun findOption(sku: String): ProductOptionDto? = options.findBySku(sku)?.toDto()

    fun findSizeOption(originalSku: String, targetSize: String): ProductOptionDto? {
        val original = options.findBySku(originalSku) ?: return null
        return options.findByProductIdAndColorCodeAndSizeCode(
            checkNotNull(original.product.id),
            original.colorCode,
            targetSize,
        )?.toDto()
    }
}

internal fun ProductOption.toDto() = ProductOptionDto(product.productCode, product.productName, sku, colorCode, sizeCode)
