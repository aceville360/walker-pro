package com.walkerpro.app.data

import android.content.Context
import com.walkerpro.app.BuildConfig
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class RegBody(val installationId: String, val platform: String = "android")
data class TokenResponse(val token: String)
data class StepRec(val startTime: Long, val endTime: Long, val startTimeZone: String, val stepCount: Long, val origin: String?, val method: Int)
data class StepsBody(val localDate: String, val records: List<StepRec>)
data class IngestResponse(
    val balance: Int, val credited: Int, val streak: Int, val dailyCap: Int,
    val steps: Int, val flags: List<String> = emptyList(), val groupCount: Int = 0
)
data class LedgerEntry(val ts: Long, val delta: Int, val kind: String, val note: String?)
data class WalletResponse(
    val balance: Int, val todayPoints: Int, val todaySteps: Int, val streak: Int,
    val ledger: List<LedgerEntry> = emptyList()
)
data class Item(val id: String, val name: String, val cost: Int, val tag: String)
data class CatalogResponse(val items: List<Item>)
data class RedeemBody(val itemId: String, val idempotencyKey: String)
data class Redemption(val id: String, val itemId: String, val cost: Int, val status: String, val voucher: String?)
data class RedeemResponse(val balance: Int, val redemption: Redemption? = null, val error: String? = null)
data class GroupS(val id: String, val name: String, val goal: Int, val members: Int)
data class GroupsResponse(val items: List<GroupS>)
data class FeedItem(val installation_id: String, val steps: Int, val points: Int, val prevSteps: Int = 0)
data class FeedResponse(val date: String, val items: List<FeedItem>)
data class Message(
    val id: String, val group_id: String, val installation_id: String, val body: String,
    val created_at: Long, val reply_to: String? = null, val gif: String? = null,
    val reactions: String? = null
)
data class DmRequest(val id: String, val from_id: String, val to_id: String, val status: String)
data class DmRequestsResponse(val incoming: List<DmRequest>, val outgoing: List<DmRequest>)
data class DmMessage(val id: String, val from_id: String, val to_id: String, val body: String, val created_at: Long)
data class DmMessagesResponse(val items: List<DmMessage>)
data class MessagesResponse(val items: List<Message>)
data class Alert(val id: String, val kind: String, val text: String, val created_at: Long, val seen: Int)
data class AlertsResponse(val items: List<Alert>)
data class Friend(val installation_id: String, val today: Int, val yesterday: Int)
data class FriendsResponse(val items: List<Friend>)
data class CompareSide(val today: Int, val yesterday: Int, val id: String? = null)
data class CompareResponse(val me: CompareSide, val other: CompareSide)
data class MeResponse(val installation_id: String, val name: String?, val plan: String?)
data class SubscriptionResponse(val plan: String, val dailyCap: Int, val price: String?)

interface WalkerApi {
    @POST("v1/register") suspend fun register(@Body b: RegBody): TokenResponse
    @POST("v1/steps") suspend fun steps(
        @Header("Authorization") auth: String,
        @Header("X-Integrity-Token") integrity: String?,
        @Body b: StepsBody
    ): IngestResponse
    @GET("v1/wallet") suspend fun wallet(@Header("Authorization") auth: String): WalletResponse
    @GET("v1/catalog") suspend fun catalog(): CatalogResponse
    @POST("v1/redeem") suspend fun redeem(@Header("Authorization") auth: String, @Body b: RedeemBody): RedeemResponse
    @GET("v1/groups") suspend fun groups(@Header("Authorization") auth: String): GroupsResponse
    @POST("v1/groups") suspend fun createGroup(@Header("Authorization") auth: String, @Body b: Map<String, String>): GroupS
    @GET("v1/feed") suspend fun feed(@Header("Authorization") auth: String, @Query("groupId") groupId: String): FeedResponse
    @POST("v1/groups/join") suspend fun joinGroup(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @GET("v1/messages") suspend fun messages(@Header("Authorization") auth: String, @Query("groupId") groupId: String): MessagesResponse
    @POST("v1/messages") suspend fun sendMessage(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @POST("v1/messages/reaction") suspend fun react(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @POST("v1/dm/request") suspend fun dmRequest(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @GET("v1/dm/requests") suspend fun dmRequests(@Header("Authorization") auth: String): DmRequestsResponse
    @POST("v1/dm/requests/respond") suspend fun respondRequest(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @GET("v1/dm") suspend fun dmThread(@Header("Authorization") auth: String, @Query("peer") peer: String): DmMessagesResponse
    @POST("v1/dm") suspend fun sendDm(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @POST("v1/subscription/verify") suspend fun verifySubscription(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @GET("v1/alerts") suspend fun alerts(@Header("Authorization") auth: String): AlertsResponse
    @POST("v1/alerts/seen") suspend fun alertsSeen(@Header("Authorization") auth: String): Any
    @GET("v1/friends") suspend fun friends(@Header("Authorization") auth: String): FriendsResponse
    @POST("v1/follow") suspend fun follow(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @GET("v1/compare") suspend fun compare(@Header("Authorization") auth: String, @Query("other") other: String): CompareResponse
    @GET("v1/me") suspend fun me(@Header("Authorization") auth: String): MeResponse
    @POST("v1/profile") suspend fun profile(@Header("Authorization") auth: String, @Body b: Map<String, String>): Any
    @GET("v1/subscription") suspend fun subscription(@Header("Authorization") auth: String): SubscriptionResponse
    @POST("v1/subscription") suspend fun upgrade(@Header("Authorization") auth: String): Any
}

/** Token + API access for the Walker Pro backend. */
object Walker {
    private const val PREFS = "walker_api"
    private lateinit var prefs: android.content.SharedPreferences

    fun init(c: Context) { prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    var token: String?
        get() = prefs.getString("token", null)
        set(v) { prefs.edit().putString("token", v).apply() }

    val api: WalkerApi by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(WalkerApi::class.java)
    }

    suspend fun ensureToken(c: Context, installationId: String): String {
        token?.let { return it }
        val t = api.register(RegBody(installationId)).token
        token = t
        return t
    }

    fun authHeader(): String = "Bearer ${token ?: ""}"

    fun balanceCache(c: Context): Int = prefs.getInt("balanceCache", 0)
    fun setBalanceCache(c: Context, v: Int) { prefs.edit().putInt("balanceCache", v).apply() }

    /** Runs [block] with a valid token, re-registering once on HTTP 401. */
    suspend fun <T> withAuth(c: Context, installationId: String, block: suspend (String) -> T): T {
        val t = ensureToken(c, installationId)
        return try {
            block(t)
        } catch (e: retrofit2.HttpException) {
            if (e.code() == 401) { token = null; block(ensureToken(c, installationId)) } else throw e
        }
    }
}
