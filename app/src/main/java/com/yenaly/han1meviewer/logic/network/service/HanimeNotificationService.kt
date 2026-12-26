package com.yenaly.han1meviewer.logic.network.service

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface HanimeNotificationService {
    @GET("notifications")
    suspend fun getNotifications(
        @Query("filter") filter: String,
        @Query("page") page: Int,
    ): Response<ResponseBody>

    @GET("notifications/dropdown")
    suspend fun getNotificationDropdown(): Response<ResponseBody>

    @POST("notifications/{id}/read")
    suspend fun markNotificationRead(
        @Path("id") id: String,
        @Header("X-CSRF-TOKEN") csrfToken: String?,
        @Body body: RequestBody,
    ): Response<ResponseBody>
}
