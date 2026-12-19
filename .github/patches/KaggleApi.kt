package com.leafai.leafdeck.data

import com.google.gson.JsonObject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface KaggleApi {
    @GET("kernels/list")
    suspend fun listKernels(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20,
        @Query("group") group: String = "profile"
    ): Response<ResponseBody>

    @GET("datasets/list")
    suspend fun listDatasets(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): Response<ResponseBody>

    @POST("kernels/push")
    suspend fun pushKernel(@Body request: JsonObject): Response<ResponseBody>

    @GET("kernels/status/{owner}/{slug}")
    suspend fun kernelStatus(
        @Path("owner") owner: String,
        @Path("slug") slug: String
    ): Response<ResponseBody>
}
