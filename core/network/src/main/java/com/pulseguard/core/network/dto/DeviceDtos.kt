package com.pulseguard.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class EnrollDeviceRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("public_key_pem") val publicKeyPem: String,
)

@Serializable
data class DeviceDto(
    @SerialName("device_id") val deviceId: String,
    @SerialName("public_key_pem") val publicKeyPem: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
)
