package com.leafai.leafdeck.data

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface KaggleApi {
    @GET("kernels/list")
    suspend fun listKernels(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): Response<ResponseBody>

    @GET("datasets/list")
    suspend fun listDatasets(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): Response<ResponseBody>

    @GET("kernels/status/{ref}")
    suspend fun kernelStatus(@Path("ref") ref: String): Response<ResponseBody>
}
