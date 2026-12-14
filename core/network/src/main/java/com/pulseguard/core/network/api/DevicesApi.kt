package com.pulseguard.core.network.api

import com.pulseguard.core.network.dto.DeviceDto
import com.pulseguard.core.network.dto.EnrollDeviceRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface DevicesApi {
    @POST("devices/enroll")
    suspend fun enrollDevice(@Body request: EnrollDeviceRequest): DeviceDto

    @GET("devices")
    suspend fun getDevices(): List<DeviceDto>

    @DELETE("devices/{device_id}")
    suspend fun deleteDevice(@Path("device_id") deviceId: String): Response<Unit>
}
