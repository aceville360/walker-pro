package com.walkerpro.app.data

import com.google.gson.GsonBuilder
import retrofit2.Response
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Subset of upstream `StepUpEndPoints` needed for M2.
 * Base URL: https://stepup-api.azurewebsites.net
 * Auth headers (userid / usertoken / usertype) are added by an OkHttp interceptor upstream;
 * M2 sends them through Retrofit @Header parameters once auth exists.
 */
interface StepUpApi {

    @POST("activity/v8/{installation_id}")
    suspend fun syncSteps(
        @Path("installation_id") installationId: String,
        @Query("steps") steps: Int,
        @Query("calories") calories: String,
        @Query("distance") distance: String,
        @Query("dateTime") dateTime: String,
        @Query("background") background: String,
        @Query("historyReadError") historyReadError: Boolean,
        @Body body: SyncBody
    ): Response<StepSyncResponse>

    companion object {
        fun create(baseUrl: String): StepUpApi {
            val gson = GsonBuilder().setLenient().create()
            val http = OkHttpClient.Builder()
                .addInterceptor(AuthInterceptor())
                .build()
            return Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(http)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(StepUpApi::class.java)
        }
    }
}
