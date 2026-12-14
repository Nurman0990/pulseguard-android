package com.pulseguard.core.network.api

import com.pulseguard.core.network.dto.SpendingSummaryDto
import retrofit2.http.GET
import retrofit2.http.Query

interface AnalyticsApi {
    @GET("analytics/spending-summary")
    suspend fun getSpendingSummary(@Query("days") days: Int = 30): SpendingSummaryDto
}
