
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

// ============================================================
// ZÁKLADNÍ DATOVÉ MODELY
// ============================================================

data class CategoryDto(
    val id: Int,
    val name: String,
    val slug: String
)

data class TownDto(
    val id: Int,
    val name: String,
    val slug: String
)

data class MeDto(
    val id: Int,
    val market: String? = "cz",
    val full_name: String,
    val email: String,
    val role: String
)

// ============================================================
// ÚVODNÍ DATA PORTÁLU
// ============================================================

data class BootstrapResponse(
    val market: String = "cz",
    val sk_enabled: Boolean = false,
    val currency: String = "CZK",
    val currency_symbol: String = "Kč",
    val categories: List<CategoryDto> = emptyList(),
    val towns: List<TownDto> = emptyList(),
    val me: MeDto? = null
)

// ============================================================
// INFORMACE O VERZI A AKTUALIZACI APLIKACE
// ============================================================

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

// ============================================================
// POPTÁVKY
// ============================================================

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

data class CustomerContactDto(
    val name: String,
    val email: String,
    val phone: String
)

data class RequestsListResponse(
    val requests: List<RequestItemDto> = emptyList(),
    val market: String = "cz"
)

// ============================================================
// ŘEMESLNÍCI
// ============================================================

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

data class TradespeopleListResponse(
    val tradespeople: List<TradespersonDto> = emptyList(),
    val market: String = "cz"
)

// ============================================================
// PŘIHLÁŠENÍ
// ============================================================

data class LoginRequest(
    val email: String,
    val password: String
)

data class LoginResponse(
    val ok: Boolean,
    val token: String? = null,
    val error: String? = null
)

// ============================================================
// VYTVOŘENÍ POPTÁVKY
// ============================================================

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

// ============================================================
// REAKCE ŘEMESLNÍKA
// ============================================================

data class OfferPayload(
    val message: String,
    val price: Double,
    val timeline: String
)

// ============================================================
// OBECNÁ ODPOVĚĎ SERVERU
// ============================================================

data class GenericActionResponse(
    val ok: Boolean,
    val message: String? = null,
    val error: String? = null
)

// ============================================================
// API ROZHRANÍ
// ============================================================

interface PortalApi {

    // --------------------------------------------------------
    // Úvodní data portálu
    // --------------------------------------------------------

    @GET("api/bootstrap")
    suspend fun getBootstrap(
        @Header("Authorization") auth: String? = null,
        @Query("market") market: String? = null
    ): BootstrapResponse

    // --------------------------------------------------------
    // Informace o verzi aplikace
    // --------------------------------------------------------

    @GET("api/app-version")
    suspend fun getAppVersion(
        @Query("market") market: String? = null
    ): AppVersionResponse

    // --------------------------------------------------------
    // Seznam poptávek
    // --------------------------------------------------------

    @GET("api/requests")
    suspend fun getRequests(
        @Query("market") market: String? = null,
        @Query("category_id") categoryId: Int? = null,
        @Query("town_id") townId: Int? = null,
        @Query("q") query: String? = null
    ): RequestsListResponse

    // --------------------------------------------------------
    // Detail poptávky
    // --------------------------------------------------------

    @GET("api/requests/{id}")
    suspend fun getRequestDetail(
        @Path("id") id: Int,
        @Header("Authorization") auth: String? = null
    ): RequestItemDto

    // --------------------------------------------------------
    // Vytvoření nové poptávky
    // --------------------------------------------------------

    @POST("api/requests")
    suspend fun createRequest(
        @Body payload: CreateRequestPayload,
        @Query("market") market: String? = null
    ): GenericActionResponse

    // --------------------------------------------------------
    // Odeslání reakce řemeslníka
    // --------------------------------------------------------

    @POST("api/requests/{id}/offers")
    suspend fun sendOffer(
        @Path("id") id: Int,
        @Header("Authorization") auth: String,
        @Body payload: OfferPayload
    ): GenericActionResponse

    // --------------------------------------------------------
    // Seznam řemeslníků
    // --------------------------------------------------------

    @GET("api/tradespeople")
    suspend fun getTradespeople(
        @Query("market") market: String? = null
    ): TradespeopleListResponse

    // --------------------------------------------------------
    // Přihlášení řemeslníka
    // --------------------------------------------------------

    @POST("api/auth/login")
    suspend fun login(
        @Body payload: LoginRequest
    ): LoginResponse

    // ========================================================
    // VYTVOŘENÍ API KLIENTA
    // ========================================================

    companion object {

        private val httpClient: OkHttpClient by lazy {

            OkHttpClient.Builder()

                .connectTimeout(
                    15,
                    TimeUnit.SECONDS
                )

                .readTimeout(
                    30,
                    TimeUnit.SECONDS
                )

                .writeTimeout(
                    30,
                    TimeUnit.SECONDS
                )

                .callTimeout(
                    45,
                    TimeUnit.SECONDS
                )

                .retryOnConnectionFailure(true)

                .build()
        }

        /**
         * Vytvoří připojení k portálu.
         *
         * Výchozí adresa je PORTAL_URL z BuildConfig.
         */

        fun create(
            baseUrl: String = BuildConfig.PORTAL_URL
        ): PortalApi {

            val normalizedUrl = baseUrl.trim().let {

                require(it.isNotBlank()) {
                    "Adresa portálu PORTAL_URL není nastavena."
                }

                require(
                    it.startsWith("https://", ignoreCase = true)
                ) {
                    "Portál musí používat zabezpečené HTTPS připojení."
                }

                it.trimEnd('/') + "/"
            }

            return Retrofit.Builder()

                .baseUrl(normalizedUrl)

                .client(httpClient)

                .addConverterFactory(
                    GsonConverterFactory.create()
                )

                .build()

                .create(PortalApi::class.java)
        }

        /**
         * Samostatné vytvoření klienta pro český portál.
         */

        fun createCzech(): PortalApi {
            return create(BuildConfig.PORTAL_URL)
        }

        /**
         * Samostatné vytvoření klienta pro slovenský portál.
         */

        fun createSlovak(): PortalApi {
            return create(BuildConfig.SK_PORTAL_URL)
        }
    }
}
