package cz.remeslnikzarohem.app.network

import cz.remeslnikzarohem.app.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class CategoryDto(val id: Int, val name: String, val slug: String)
data class TownDto(val id: Int, val name: String, val slug: String)
data class MeDto(
    val id: Int,
    val market: String? = "cz",
    val full_name: String,
    val email: String,
    val role: String
)

data class BootstrapResponse(
    val market: String = "cz",
    val sk_enabled: Boolean = false,
    val currency: String = "CZK",
    val currency_symbol: String = "Kč",
    val categories: List<CategoryDto> = emptyList(),
    val towns: List<TownDto> = emptyList(),
    val me: MeDto? = null
)

data class AppVersionResponse(
    val version: String = "1.1.0",
    val market: String = "cz",
    val sk_enabled: Boolean = false,
    val currency: String = "CZK",
    val site_name: String = "Řemeslník za rohem",
    val apk_version_code: Int = 2,
    val apk_available: Boolean = false,
    val apk_size_bytes: Long = 0L,
    val apk_download_url: String? = null,
    val approved_requests: Int = 0,
    val approved_tradespeople: Int = 0,
    val approved_reviews: Int = 0,
    val timestamp: String = ""
)

data class RequestItemDto(
    val id: Int,
    val market: String = "cz",
    val title: String,
    val description: String,
    val category_id: Int,
    val category_name_snapshot: String,
    val town_name_snapshot: String,
    val desired_timeline: String,
    val status: String,
    val max_offers: Int,
    val offers_count: Int,
    val created_at: String,
    val can_see_contact: Boolean? = false,
    val customer_contact: CustomerContactDto? = null
)

data class CustomerContactDto(val name: String, val email: String, val phone: String)
data class RequestsListResponse(val requests: List<RequestItemDto> = emptyList(), val market: String = "cz")

data class TradespersonDto(
    val id: Int,
    val market: String = "cz",
    val company_name: String,
    val full_name: String,
    val ico: String,
    val ares_verified: Boolean,
    val tariff: String,
    val availability: String,
    val avg_rating: Double,
    val review_count: Int,
    val categories: List<String> = emptyList(),
    val towns: List<String> = emptyList()
)

data class TradespeopleListResponse(val tradespeople: List<TradespersonDto> = emptyList(), val market: String = "cz")

data class LoginRequest(val email: String, val password: String)
data class LoginResponse(val ok: Boolean, val token: String? = null, val error: String? = null)

data class CreateRequestPayload(
    val market: String = "cz",
    val title: String,
    val description: String,
    val category_id: Int,
    val town_id: Int,
    val desired_timeline: String,
    val customer_name: String,
    val customer_email: String,
    val customer_phone: String
)

data class OfferPayload(val message: String, val price: Double, val timeline: String)
data class GenericActionResponse(val ok: Boolean, val message: String? = null, val error: String? = null)

interface PortalApi {
    @GET("api/bootstrap")
    suspend fun getBootstrap(
        @Header("Authorization") auth: String? = null,
        @Query("market") market: String? = null
    ): BootstrapResponse

    @GET("api/app-version")
    suspend fun getAppVersion(
        @Query("market") market: String? = null
    ): AppVersionResponse

    @GET("api/requests")
    suspend fun getRequests(
        @Query("market") market: String? = null,
        @Query("category_id") categoryId: Int? = null,
        @Query("town_id") townId: Int? = null,
        @Query("q") query: String? = null
    ): RequestsListResponse

    @GET("api/requests/{id}")
    suspend fun getRequestDetail(
        @Path("id") id: Int,
        @Header("Authorization") auth: String? = null
    ): RequestItemDto

    @POST("api/requests")
    suspend fun createRequest(
        @Body payload: CreateRequestPayload,
        @Query("market") market: String? = null
    ): GenericActionResponse

    @POST("api/requests/{id}/offers")
    suspend fun sendOffer(
        @Path("id") id: Int,
        @Header("Authorization") auth: String,
        @Body payload: OfferPayload
    ): GenericActionResponse

    @GET("api/tradespeople")
    suspend fun getTradespeople(
        @Query("market") market: String? = null
    ): TradespeopleListResponse

    @POST("api/auth/login")
    suspend fun login(@Body payload: LoginRequest): LoginResponse

    companion object {
        fun create(baseUrl: String = BuildConfig.PORTAL_URL): PortalApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(baseUrl.trimEnd('/') + "/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(PortalApi::class.java)
        }
    }
}
