package cl.duoc.louaraya.data.image

import cl.duoc.louaraya.domain.image.ProductImageStorage

internal class ServerImageStorage(
    private val staging: ProductImageStorage,
    private val download: suspend (String) -> ByteArray?
) : ProductImageStorage by staging {
    override val serverBacked = true

    override suspend fun loadFromReference(reference: String, maxDimensionPx: Int): ByteArray? =
        when {
            reference.startsWith("product:") || reference.startsWith("avatar:") -> download(reference)
            else -> staging.loadFromReference(reference, maxDimensionPx)
        }
}
