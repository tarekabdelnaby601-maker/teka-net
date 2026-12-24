package com.tarek.tekanet.data.model

/** One published app build, as the parent phone left it for the family's devices. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val path: String,
    val sizeBytes: Long,
    val checksum: String,
    val uploadedAt: Long = 0L,
    /** Below this code the app refuses to open. 0 means the update is optional. */
    val minVersionCode: Int = 0,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "versionCode" to versionCode,
        "versionName" to versionName,
        "path" to path,
        "sizeBytes" to sizeBytes,
        "checksum" to checksum,
        "uploadedAt" to uploadedAt,
        "minVersionCode" to minVersionCode,
    )

    companion object {
        fun fromMap(map: Map<String, Any?>?): UpdateInfo? {
            if (map == null) return null
            val versionCode = (map["versionCode"] as? Number)?.toInt() ?: return null
            val path = map["path"] as? String ?: return null
            return UpdateInfo(
                versionCode = versionCode,
                versionName = map["versionName"] as? String ?: "",
                path = path,
                sizeBytes = (map["sizeBytes"] as? Number)?.toLong() ?: 0L,
                checksum = map["checksum"] as? String ?: "",
                uploadedAt = (map["uploadedAt"] as? Number)?.toLong() ?: 0L,
                minVersionCode = (map["minVersionCode"] as? Number)?.toInt() ?: 0,
            )
        }
    }
}
