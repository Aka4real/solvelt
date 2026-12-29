package com.solvelt.app.core.network

import com.solvelt.app.BuildConfig
import com.solvelt.app.core.cluster.ClusterConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

enum class FiatCurrency(
    val code: String,
    val symbol: String,
    val displayCode: String,
    val presets: List<Long>,
) {
    NGN("ngn", "₦", "NGN", listOf(5_000L, 10_000L, 25_000L, 50_000L)),
    USD("usd", "$", "USD", listOf(5L, 15L, 25L, 50L)),
    EUR("eur", "€", "EUR", listOf(5L, 15L, 25L, 50L)),
    GBP("gbp", "£", "GBP", listOf(5L, 15L, 25L, 50L)),
    PHP("php", "₱", "PHP", listOf(250L, 500L, 1_000L, 2_500L)),
    MYR("myr", "RM", "MYR", listOf(20L, 50L, 100L, 250L));

    companion object {
        fun fromCode(code: String?): FiatCurrency? =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
    }
}

@Serializable
enum class RouteMode {
    @SerialName("USDC_DIRECT")
    USDC_DIRECT,

    @SerialName("SOL_DIRECT_DEVNET")
    SOL_DIRECT_DEVNET,

    @SerialName("JUP_V2_EXACT_IN")
    JUP_V2_EXACT_IN,
}

@Serializable
enum class VerifyReceiptStatus {
    @SerialName("PAID")
    PAID,

    @SerialName("UNDERPAID")
    UNDERPAID,

    @SerialName("PENDING")
    PENDING,

    @SerialName("FAILED")
    FAILED,

    @SerialName("REPLAYED")
    REPLAYED,
}

@Serializable
data class AttributionDto(
    val provider: String,
    val text: String,
    val url: String,
)

@Serializable
data class FiatRatesResponseDto(
    val currencies: List<String> = emptyList(),
    val usdcRates: Map<String, Double?> = emptyMap(),
    val solRates: Map<String, Double?> = emptyMap(),
    val cached: Boolean = false,
    val updatedAt: String = "",
    val attribution: AttributionDto? = null,
) {
    fun toDomain(): FiatRatesData {
        val usdc = buildMap {
            for (c in FiatCurrency.entries) {
                val value = usdcRates[c.code]
                if (value != null && value.isFinite() && value > 0.0) {
                    put(c, value)
                }
            }
        }
        val sol = buildMap {
            for (c in FiatCurrency.entries) {
                val value = solRates[c.code]
                if (value != null && value.isFinite() && value > 0.0) {
                    put(c, value)
                }
            }
        }
        return FiatRatesData(
            usdcRates = usdc,
            solRates = sol,
            cached = cached,
            updatedAt = updatedAt,
        )
    }
}

data class FiatRatesData(
    val usdcRates: Map<FiatCurrency, Double>,
    val solRates: Map<FiatCurrency, Double>,
    val cached: Boolean,
    val updatedAt: String,
)

@Serializable
data class LiquidTokenDto(
    val mint: String,
    val tokenType: String = "spl",
    val name: String = "",
    val symbol: String = "",
    val decimals: Int = 6,
    val balance: String = "0",
    val balanceRaw: String? = null,
    val priceUsd: String? = null,
    val valueUsd: String? = null,
    val totalReserveInUsd: String? = null,
    val coingeckoCoinId: String? = null,
    val h24PriceChangePercentage: String? = null,
)

@Serializable
data class LiquidTokensResponseDto(
    val wallet: String,
    val cluster: String,
    val tokens: List<LiquidTokenDto> = emptyList(),
    val cached: Boolean = false,
    val updatedAt: String = "",
    val attribution: List<AttributionDto> = emptyList(),
)

@Serializable
data class PosQuoteRequestDto(
    val invoiceId: String? = null,
    val taker: String,
    val merchantInput: String,
    val targetUsdcAtomic: String,
    val inputMint: String? = null,
    val slippageBps: Int = 50,
    val cluster: String,
)

@Serializable
data class PosQuoteResponseDto(
    val invoiceId: String? = null,
    val cluster: String,
    val routeMode: RouteMode,
    val taker: String,
    val merchantInput: String,
    val merchantPubkey: String,
    val skrDomain: String? = null,
    val inputMint: String,
    val outputMint: String,
    val inAmountAtomic: String,
    val expectedUsdcAtomic: String,
    val minGuaranteedUsdcAtomic: String,
    val minGuaranteedLamports: String? = null,
    val solUsdRate: Double? = null,
    val unsignedTxBase64: String? = null,
    val lastValidBlockHeight: String? = null,
    val requestId: String? = null,
    val router: String? = null,
    val priceImpactPct: Double? = null,
    val topUpRequoted: Boolean = false,
    val attribution: List<AttributionDto> = emptyList(),
)

@Serializable
data class PosExecuteRequestDto(
    val signedTxBase64: String,
    val requestId: String? = null,
    val routeMode: RouteMode,
    val cluster: String,
    val lastValidBlockHeight: String? = null,
)

@Serializable
data class PosExecuteResponseDto(
    val signature: String,
    val explorerUrl: String,
    val routeMode: RouteMode,
    val cluster: String,
    val slot: String? = null,
    val totalOutputAmount: String? = null,
)

@Serializable
data class VerifyReceiptRequestDto(
    val signature: String,
    val merchantPubkey: String,
    val expectedMint: String,
    val minExpectedAtomic: String,
    val cluster: String,
    val invoiceId: String? = null,
    val createdAfterEpochSec: Long? = null,
)

@Serializable
data class VerifyReceiptResponseDto(
    val status: VerifyReceiptStatus,
    val receivedAtomic: String,
    val shortfallAtomic: String,
    val slot: Long? = null,
    val confirmedAt: String? = null,
    val explorerUrl: String,
    val reason: String? = null,
    val claimedInvoiceId: String? = null,
)

@Serializable
data class FindPaymentRequestDto(
    val merchantPubkey: String,
    val expectedMint: String? = null,
    val minExpectedAtomic: String,
    val invoiceId: String? = null,
    val createdAfterEpochSec: Long? = null,
    val cluster: String? = null,
    val allowDevnetSolFallback: Boolean = false,
    val minExpectedSolLamports: String? = null,
    val ignoredSignatures: List<String> = emptyList(),
)

@Serializable
data class FindPaymentResponseDto(
    val found: Boolean = false,
    val signature: String? = null,
    val receipt: VerifyReceiptResponseDto? = null,
    val settledMint: String? = null,
    val minExpectedAtomic: String? = null,
)

@Serializable
data class TokenSearchItemDto(
    val mint: String,
    val symbol: String = "",
    val name: String = "",
    val priceUsd: String? = null,
    val reserveUsd: String? = null,
    val imageUrl: String? = null,
    val isVerifiedRwa: Boolean = false,
    val issuerName: String? = null,
)

@Serializable
data class TokenSearchResponseDto(
    val query: String = "",
    val results: List<TokenSearchItemDto> = emptyList(),
    val attribution: List<AttributionDto> = emptyList(),
)

@Serializable
data class CloudReceiptDto(
    val invoiceId: String,
    val cluster: String,
    val fiatDisplay: String = "",
    val subtotalFiatDisplay: String = "",
    val taxLabel: String = "VAT",
    val taxRateBps: Int = 0,
    val taxFiatDisplay: String = "",
    val receivedDisplay: String,
    val receivedUsdcEquivalent: Double = 0.0,
    val settlementSymbol: String = "USDC",
    val receivedAtomic: String,
    val merchantLabel: String = "",
    val merchantPubkey: String,
    val signature: String,
    val explorerUrl: String = "",
    val slot: Long? = null,
    val tipPercent: Int = 0,
    val splitCount: Int = 1,
    val itemNote: String = "",
    val verifiedAtEpochMs: Long,
)

@Serializable
data class CloudReceiptsResponseDto(
    val receipts: List<CloudReceiptDto> = emptyList(),
)

@Serializable
data class SaveCloudReceiptResponseDto(
    val ok: Boolean = true,
    val receipt: CloudReceiptDto,
)

@Serializable
enum class XrayVerdict {
    @SerialName("VERIFIED_RWA")
    VERIFIED_RWA,

    @SerialName("SAFE")
    SAFE,

    @SerialName("CAUTION")
    CAUTION,

    @SerialName("DANGER")
    DANGER,
}

@Serializable
data class XrayTokenDto(
    val name: String? = null,
    val symbol: String? = null,
    val decimals: Int? = null,
    val imageUrl: String? = null,
    val coingeckoCoinId: String? = null,
    val gtVerified: Boolean = false,
    val gtScore: Double? = null,
)

@Serializable
data class XrayOhlcvCandleDto(
    val t: Long,
    val o: Double,
    val h: Double,
    val l: Double,
    val c: Double,
    val v: Double = 0.0,
)

@Serializable
data class XrayMarketDto(
    val priceUsd: String? = null,
    val fdvUsd: String? = null,
    val marketCapUsd: String? = null,
    val volume24hUsd: String? = null,
    val totalReserveInUsd: String? = null,
    val uniqueTraders24hTopPool: Int? = null,
    val uniqueTraders24hTopPoolsSum: Int? = null,
    val topPoolAddress: String? = null,
    val priceChange24hPct: Double? = null,
    val priceChange7dPct: Double? = null,
    val sparkline24h: List<Double> = emptyList(),
    val ohlcv24h: List<XrayOhlcvCandleDto> = emptyList(),
    val ohlcv7d: List<XrayOhlcvCandleDto> = emptyList(),
)

@Serializable
data class SolanaRwaMarketItemDto(
    val mint: String,
    val coinId: String = "",
    val symbol: String,
    val name: String,
    val rwaId: String = "",
    val rwaSymbol: String = "",
    val rwaName: String = "",
    val assetType: String? = null,
    val issuerName: String = "",
    val priceUsd: Double? = null,
    val priceChange24hPct: Double? = null,
)

@Serializable
data class SolanaRwaMarketsResponseDto(
    val updatedAt: String = "",
    val cached: Boolean = false,
    val count: Int = 0,
    val items: List<SolanaRwaMarketItemDto> = emptyList(),
    val attribution: AttributionDto? = null,
)

@Serializable
data class XraySecurityDto(
    val mintAuthority: String? = null,
    val freezeAuthority: String? = null,
    val mintAuthorityEnabled: Boolean = false,
    val freezeAuthorityEnabled: Boolean = false,
    val authoritiesExempted: Boolean = false,
    val isNsfw: Boolean = false,
)

@Serializable
data class XrayRwaVerificationDto(
    val verified: Boolean = false,
    val badge: String? = null,
    val issuerId: String? = null,
    val issuerName: String? = null,
    val coinId: String? = null,
    val rwaId: String? = null,
    val rwaSymbol: String? = null,
    val assetType: String? = null,
)

@Serializable
data class XrayTopHolderDto(
    val rank: Int? = null,
    val address: String? = null,
    val label: String? = null,
    val amount: String? = null,
    val percentage: String? = null,
    val value: String? = null,
)

@Serializable
data class XrayHoldersDto(
    val count: Int? = null,
    val distributionPercentage: Map<String, JsonPrimitive?> = emptyMap(),
    val topHolders: List<XrayTopHolderDto>? = null,
) {
    fun top10HolderPct(): Double? = distributionPercentage["top_10"]?.doubleOrNull
}

@Serializable
data class XrayTradesDto(
    val totalChecked: Int = 0,
    val anomalousCount: Int = 0,
    val anomalousPct: Double = 0.0,
    val anomalousTimestampsSec: List<Long> = emptyList(),
)

@Serializable
data class XrayIndicatorDto(
    val code: String,
    val severity: String,
    val message: String,
)

@Serializable
data class TokenXrayResponseDto(
    val mint: String,
    val network: String = "solana",
    val verdict: XrayVerdict,
    val riskScore: Int = 0,
    val disclaimer: String = "",
    val rwaAuthorityExplainer: String? = null,
    val token: XrayTokenDto = XrayTokenDto(),
    val market: XrayMarketDto = XrayMarketDto(),
    val security: XraySecurityDto = XraySecurityDto(),
    val rwaVerification: XrayRwaVerificationDto = XrayRwaVerificationDto(),
    val holders: XrayHoldersDto = XrayHoldersDto(),
    val trades: XrayTradesDto = XrayTradesDto(),
    val indicators: List<XrayIndicatorDto> = emptyList(),
    val cached: Boolean = false,
    val attribution: List<AttributionDto> = emptyList(),
)

@Serializable
data class QuickBuyQuoteRequestDto(
    val inputMint: String,
    val outputMint: String,
    val inAmountAtomic: String,
    val taker: String? = null,
    val slippageBps: Int = 100,
)

@Serializable
data class QuickBuyQuoteResponseDto(
    val inputMint: String,
    val outputMint: String,
    val inAmountAtomic: String,
    val expectedOutAtomic: String,
    val minOutAtomic: String,
    val slippageBps: Int = 100,
    val priceImpactPct: Double? = null,
    val router: String? = null,
    val unsignedTxBase64: String? = null,
    val lastValidBlockHeight: String? = null,
    val requestId: String? = null,
    val previewOnly: Boolean = false,
    val attribution: List<AttributionDto> = emptyList(),
)

@Serializable
data class PulsePnlDto(
    val available: Boolean = false,
    val totalRealizedPnlUsd: JsonPrimitive? = null,
    val totalUnrealizedPnlUsd: JsonPrimitive? = null,
) {
    fun realizedUsd(): Double? = totalRealizedPnlUsd?.doubleOrNull?.takeIf { it.isFinite() }
    fun unrealizedUsd(): Double? = totalUnrealizedPnlUsd?.doubleOrNull?.takeIf { it.isFinite() }
}

@Serializable
data class PulseHoldingDto(
    val network: String = "solana",
    val mint: String,
    val tokenType: String = "spl",
    val name: String = "",
    val symbol: String = "",
    val decimals: Int = 0,
    val coingeckoCoinId: String? = null,
    val balance: String = "0",
    val balanceRaw: String? = null,
    val priceUsd: String? = null,
    val valueUsd: String? = null,
    val h24PriceChangePercentage: String? = null,
)

@Serializable
data class TopCryptoMoverDto(
    val mint: String,
    val symbol: String,
    val name: String,
    val change24hPct: Double,
    val priceUsd: String? = null,
    val valueUsd: String? = null,
)

@Serializable
data class TopRwaMoverDto(
    val id: String,
    val symbol: String,
    val name: String,
    val assetType: String? = null,
    val currentPriceUsd: Double? = null,
    val change24hPct: Double,
    val mint: String? = null,
)

@Serializable
data class CatalystInsightDto(
    val title: String = "",
    val oneLiner: String = "",
    val relatedCoinIds: List<String> = emptyList(),
    val postedAt: String? = null,
)

@Serializable
data class WalletPulseResponseDto(
    val walletAddress: String,
    val network: String = "solana",
    val totalValueUsd: JsonPrimitive? = null,
    val totalHoldings: Int = 0,
    val pnl: PulsePnlDto = PulsePnlDto(),
    val holdings: List<PulseHoldingDto> = emptyList(),
    val skrHandle: String? = null,
    val topCryptoMover: TopCryptoMoverDto? = null,
    val topRwaMover: TopRwaMoverDto? = null,
    val catalyst: CatalystInsightDto? = null,
    val cached: Boolean = false,
    val updatedAt: String = "",
    val attribution: List<AttributionDto> = emptyList(),
) {
    fun totalUsd(): Double? = totalValueUsd?.doubleOrNull?.takeIf { it.isFinite() }
}

@Serializable
data class SgtCheckResponseDto(
    val wallet: String,
    val hasSgt: Boolean = false,
    val mintCount: Int = 0,
)

@Serializable
data class UserProfileDto(
    val id: String,
    val email: String? = null,
    val walletAddress: String? = null,
    val authProvider: String = "email",
    val hasPassword: Boolean = false,
    val accountRole: String = "personal",
    val fullName: String = "",
    val displayHandle: String = "",
    val phone: String = "",
    val country: String = "Nigeria",
    val preferredCurrency: String = "ngn",
    val onboardingCompleted: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class MerchantProfileDto(
    val userId: String = "",
    val businessName: String = "",
    val businessCategory: String = "Retail",
    val businessAddress: String = "",
    val businessEmail: String = "",
    val businessPhone: String = "",
    val taxId: String = "",
    val taxRateBps: Int = 0,
    val taxLabel: String = "VAT",
    val invoicePrefix: String = "SV",
    val defaultCurrency: String = "ngn",
    val receivingWallet: String = "",
    val receiptFooter: String = "Thank you for your business!",
    val logoBase64: String = "",
    val isRegistered: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
    val merchantTier: String = "commercial",
)

@Serializable
data class UserWalletDto(
    val id: String,
    val cluster: String,
    val address: String,
    val label: String = "",
    val isActive: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class AccountPreferencesDto(
    val defaultCurrency: String = "ngn",
    val defaultSlippageBps: Int = 100,
    val autoWatchPayments: Boolean = true,
    val cloudReceiptsEnabled: Boolean = true,
    val requireConfirmHighValue: Boolean = true,
    val hideBalancesByDefault: Boolean = false,
    val soundboxEnabled: Boolean = true,
    val notifyPaymentConfirmed: Boolean = true,
    val notifyFraudAlerts: Boolean = true,
    val notifyWatchlistMovers: Boolean = true,
    val notifySecurityAlerts: Boolean = true,
)

@Serializable
data class AddUserWalletRequestDto(
    val cluster: String,
    val address: String,
    val label: String = "",
    val setActive: Boolean = true,
)

@Serializable
data class UserWalletsResponseDto(
    val wallets: List<UserWalletDto> = emptyList(),
    val user: UserProfileDto? = null,
    val merchant: MerchantProfileDto? = null,
)

@Serializable
data class UpdatePreferencesResponseDto(
    val preferences: AccountPreferencesDto = AccountPreferencesDto(),
    val user: UserProfileDto? = null,
    val merchant: MerchantProfileDto? = null,
    val wallets: List<UserWalletDto>? = null,
)

@Serializable
data class AccountSessionInfoDto(
    val id: String,
    val deviceLabel: String = "Android",
    val createdAt: String = "",
    val expiresAt: String = "",
    val isCurrent: Boolean = false,
)

@Serializable
data class AccountSessionsResponseDto(
    val sessions: List<AccountSessionInfoDto> = emptyList(),
)

@Serializable
data class AuthSessionResponseDto(
    val token: String,
    val expiresAt: String = "",
    val isNewUser: Boolean = false,
    val user: UserProfileDto,
    val merchant: MerchantProfileDto,
    val wallets: List<UserWalletDto> = emptyList(),
    val preferences: AccountPreferencesDto = AccountPreferencesDto(),
)

@Serializable
data class ProfileEnvelopeResponseDto(
    val user: UserProfileDto,
    val merchant: MerchantProfileDto,
    val wallets: List<UserWalletDto> = emptyList(),
    val preferences: AccountPreferencesDto = AccountPreferencesDto(),
)

@Serializable
data class OkResponseDto(
    val ok: Boolean = true,
)

@Serializable
data class UserEnvelopeResponseDto(
    val ok: Boolean = true,
    val user: UserProfileDto,
)

@Serializable
data class EmailSignUpRequestDto(
    val email: String,
    val password: String,
    val fullName: String = "",
    val preferredCurrency: String = "ngn",
    val country: String = "Nigeria",
    val deviceLabel: String = "Android",
)

@Serializable
data class EmailSignInRequestDto(
    val email: String,
    val password: String,
    val deviceLabel: String = "Android",
)

@Serializable
data class ChangePasswordRequestDto(
    val currentPassword: String? = null,
    val newPassword: String,
    val email: String? = null,
)

@Serializable
data class WalletNonceRequestDto(
    val walletAddress: String? = null,
)

@Serializable
data class WalletNonceResponseDto(
    val nonce: String,
    val domain: String,
    val uri: String,
    val statement: String,
    val issuedAt: String,
    val expirationTime: String,
    val message: String,
)

@Serializable
data class WalletVerifyRequestDto(
    val walletAddress: String,
    val nonce: String,
    val signedMessageBase64: String,
    val signatureBase64: String,
    val linkToCurrentSession: Boolean = false,
    val deviceLabel: String = "Android",
    val cluster: String? = null,
)

@Serializable
data class UpdateUserProfileRequestDto(
    val fullName: String,
    val displayHandle: String,
    val email: String? = null,
    val phone: String,
    val country: String,
    val preferredCurrency: String,
    val accountRole: String,
    val onboardingCompleted: Boolean? = null,
)

@Serializable
data class UpdateMerchantProfileRequestDto(
    val businessName: String,
    val businessCategory: String,
    val businessAddress: String,
    val businessEmail: String,
    val businessPhone: String,
    val taxId: String,
    val taxRateBps: Int,
    val taxLabel: String,
    val invoicePrefix: String,
    val defaultCurrency: String,
    val receivingWallet: String,
    val receiptFooter: String,
    val logoBase64: String,
    val isRegistered: Boolean,
    val completeOnboarding: Boolean? = null,
    val merchantTier: String = "commercial",
)

@Serializable
data class ProxyErrorDto(
    val error: String? = null,
    val router: String? = null,
    val errorCode: Int? = null,
)

class SolVeltApiException(
    val statusCode: Int,
    message: String,
    val router: String? = null,
    val errorCode: Int? = null,
) : Exception(message)

/**
 * Ktor HTTP client for the SolVelt Cloudflare Worker proxy (`proxy/`).
 * Only knows [baseUrl]; zero upstream CoinGecko, Jupiter, or paid RPC API keys exist in Android.
 */
class SolVeltApiClient(
    private val baseUrl: String = BuildConfig.SOLVELT_PROXY_URL,
    engine: HttpClientEngine = OkHttp.create {
        config {
            connectTimeout(15, TimeUnit.SECONDS)
            readTimeout(30, TimeUnit.SECONDS)
            writeTimeout(30, TimeUnit.SECONDS)
        }
    },
) : AutoCloseable {

    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val client = HttpClient(engine) {
        install(ContentNegotiation) {
            json(jsonCodec)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 35_000
            socketTimeoutMillis = 30_000
        }
    }

    private data class CacheEntry<T>(
        val value: T,
        val storedAtMs: Long,
    )

    internal var nowMs: () -> Long = { System.nanoTime() / 1_000_000L }

    private val fiatRatesCacheMutex = Mutex()
    private val fiatRatesCache = mutableMapOf<String, CacheEntry<FiatRatesData>>()

    private val rwaCacheMutex = Mutex()
    private var rwaCacheEntry: CacheEntry<SolanaRwaMarketsResponseDto>? = null

    private val cleanBase: String
        get() = baseUrl.trimEnd('/')

    suspend fun fetchFiatRates(
        currencies: List<FiatCurrency> = FiatCurrency.entries,
        forceRefresh: Boolean = false,
    ): FiatRatesData = fiatRatesCacheMutex.withLock {
        val cacheKey = currencies.map { it.code }.distinct().sorted().joinToString(",")
        if (!forceRefresh) {
            val cached = fiatRatesCache[cacheKey]
            val ageMs = cached?.let { nowMs() - it.storedAtMs }
            if (cached != null && ageMs != null && ageMs in 0 until FIAT_RATES_CACHE_TTL_MS) {
                return@withLock cached.value
            }
        }
        val joined = currencies.joinToString(",") { it.code }
        val response = client.get("$cleanBase/v1/fiat/rates") {
            parameter("currencies", joined)
            header(HttpHeaders.Accept, ContentType.Application.Json)
        }
        val fresh = decodeOrThrow<FiatRatesResponseDto>(response).toDomain()
        fiatRatesCache[cacheKey] = CacheEntry(value = fresh, storedAtMs = nowMs())
        fresh
    }

    suspend fun fetchLiquidTokens(
        wallet: String,
        cluster: ClusterConfig,
    ): LiquidTokensResponseDto {
        val response = client.get("$cleanBase/v1/pos/liquid-tokens") {
            parameter("wallet", wallet)
            parameter("cluster", cluster.proxyCluster)
            header(HttpHeaders.Accept, ContentType.Application.Json)
        }
        return decodeOrThrow(response)
    }

    suspend fun requestPosQuote(request: PosQuoteRequestDto): PosQuoteResponseDto {
        val response = client.post("$cleanBase/v1/pos/quote") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun executePosPayment(request: PosExecuteRequestDto): PosExecuteResponseDto {
        val response = client.post("$cleanBase/v1/pos/execute") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun verifyReceipt(request: VerifyReceiptRequestDto): VerifyReceiptResponseDto {
        val response = client.post("$cleanBase/v1/pos/verify-receipt") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun findIncomingPayment(request: FindPaymentRequestDto): FindPaymentResponseDto {
        val response = client.post("$cleanBase/v1/pos/find-payment") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun searchSolanaTokens(query: String): TokenSearchResponseDto {
        val response = client.get("$cleanBase/v1/token/search") {
            parameter("q", query.trim())
            header(HttpHeaders.Accept, ContentType.Application.Json)
        }
        return decodeOrThrow(response)
    }

    suspend fun fetchTokenXray(mint: String): TokenXrayResponseDto {
        val response = client.get("$cleanBase/v1/token/${mint.trim()}/xray") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
        }
        return decodeOrThrow(response)
    }

    suspend fun requestQuickBuyQuote(request: QuickBuyQuoteRequestDto): QuickBuyQuoteResponseDto {
        val response = client.post("$cleanBase/v1/swap/quote") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun fetchWalletPulse(wallet: String): WalletPulseResponseDto {
        val response = client.get("$cleanBase/v1/wallet/${wallet.trim()}/pulse") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
        }
        return decodeOrThrow(response)
    }

    suspend fun checkSeekerGenesisToken(wallet: String): SgtCheckResponseDto {
        val response = client.get("$cleanBase/v1/identity/check-sgt") {
            parameter("wallet", wallet.trim())
            header(HttpHeaders.Accept, ContentType.Application.Json)
        }
        return decodeOrThrow(response)
    }

    suspend fun fetchSolanaRwaMarkets(forceRefresh: Boolean = false): SolanaRwaMarketsResponseDto =
        rwaCacheMutex.withLock {
            if (!forceRefresh) {
                val cached = rwaCacheEntry
                val ageMs = cached?.let { nowMs() - it.storedAtMs }
                if (cached != null && ageMs != null && ageMs in 0 until RWA_CACHE_TTL_MS) {
                    return@withLock cached.value
                }
            }
            val response = client.get("$cleanBase/v1/rwas/solana") {
                header(HttpHeaders.Accept, ContentType.Application.Json)
            }
            val fresh = decodeOrThrow<SolanaRwaMarketsResponseDto>(response)
            rwaCacheEntry = CacheEntry(value = fresh, storedAtMs = nowMs())
            fresh
        }

    suspend fun fetchCloudReceipts(bearerToken: String): CloudReceiptsResponseDto {
        val response = client.get("$cleanBase/v1/receipts") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun saveCloudReceipt(
        bearerToken: String,
        receipt: CloudReceiptDto,
    ): SaveCloudReceiptResponseDto {
        val response = client.post("$cleanBase/v1/receipts") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
            setBody(receipt)
        }
        return decodeOrThrow(response)
    }

    suspend fun deleteCloudReceipt(
        bearerToken: String,
        signature: String,
    ): OkResponseDto {
        val encodedSig = signature.trim().encodeURLPathPart()
        val response = client.delete("$cleanBase/v1/receipts/$encodedSig") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun signUpWithEmail(request: EmailSignUpRequestDto): AuthSessionResponseDto {
        val response = client.post("$cleanBase/v1/auth/signup") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun signInWithEmail(request: EmailSignInRequestDto): AuthSessionResponseDto {
        val response = client.post("$cleanBase/v1/auth/signin") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun requestWalletNonce(walletAddress: String? = null): WalletNonceResponseDto {
        val response = client.post("$cleanBase/v1/auth/wallet/nonce") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            setBody(WalletNonceRequestDto(walletAddress = walletAddress))
        }
        return decodeOrThrow(response)
    }

    suspend fun verifyWalletSignIn(
        request: WalletVerifyRequestDto,
        bearerToken: String? = null,
    ): AuthSessionResponseDto {
        val response = client.post("$cleanBase/v1/auth/wallet/verify") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            bearerToken?.takeIf { it.isNotBlank() }?.let {
                header(HttpHeaders.Authorization, "Bearer $it")
            }
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun signOut(bearerToken: String): OkResponseDto {
        val response = client.post("$cleanBase/v1/auth/signout") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun changePassword(
        bearerToken: String,
        request: ChangePasswordRequestDto,
    ): UserEnvelopeResponseDto {
        val response = client.post("$cleanBase/v1/auth/change-password") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun fetchMyProfile(bearerToken: String): ProfileEnvelopeResponseDto {
        val response = client.get("$cleanBase/v1/profile/me") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun updateUserProfile(
        bearerToken: String,
        request: UpdateUserProfileRequestDto,
    ): ProfileEnvelopeResponseDto {
        val response = client.put("$cleanBase/v1/profile/user") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun updateMerchantProfile(
        bearerToken: String,
        request: UpdateMerchantProfileRequestDto,
    ): ProfileEnvelopeResponseDto {
        val response = client.put("$cleanBase/v1/profile/merchant") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun completeOnboarding(bearerToken: String): ProfileEnvelopeResponseDto {
        val response = client.post("$cleanBase/v1/profile/onboarding/complete") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $bearerToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun fetchUserWallets(authToken: String): UserWalletsResponseDto {
        val response = client.get("$cleanBase/v1/profile/wallets") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $authToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun addUserWallet(
        authToken: String,
        req: AddUserWalletRequestDto,
    ): UserWalletsResponseDto {
        val response = client.post("$cleanBase/v1/profile/wallets") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $authToken")
            setBody(req)
        }
        return decodeOrThrow(response)
    }

    suspend fun setActiveUserWallet(
        authToken: String,
        walletId: String,
    ): UserWalletsResponseDto {
        val encodedId = walletId.trim().encodeURLPathPart()
        val response = client.put("$cleanBase/v1/profile/wallets/$encodedId/active") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $authToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun deleteUserWallet(
        authToken: String,
        walletId: String,
    ): UserWalletsResponseDto {
        val encodedId = walletId.trim().encodeURLPathPart()
        val response = client.delete("$cleanBase/v1/profile/wallets/$encodedId") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $authToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun updateAccountPreferences(
        authToken: String,
        prefs: AccountPreferencesDto,
    ): UpdatePreferencesResponseDto {
        val response = client.put("$cleanBase/v1/profile/preferences") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $authToken")
            setBody(prefs)
        }
        return decodeOrThrow(response)
    }

    suspend fun fetchAccountSessions(authToken: String): AccountSessionsResponseDto {
        val response = client.get("$cleanBase/v1/profile/sessions") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $authToken")
        }
        return decodeOrThrow(response)
    }

    suspend fun revokeOtherSessions(authToken: String): OkResponseDto {
        val response = client.post("$cleanBase/v1/auth/logout-others") {
            header(HttpHeaders.Accept, ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer $authToken")
        }
        return decodeOrThrow(response)
    }

    private suspend inline fun <reified T> decodeOrThrow(response: HttpResponse): T {
        if (response.status.isSuccess()) {
            return response.body()
        }
        val rawBody = runCatching { response.bodyAsText() }.getOrDefault("")
        val parsedErr = runCatching {
            jsonCodec.decodeFromString(ProxyErrorDto.serializer(), rawBody)
        }.getOrNull()
        val detail = buildString {
            append(parsedErr?.error?.takeIf { it.isNotBlank() } ?: "Proxy HTTP ${response.status.value}")
            parsedErr?.router?.let { append(" [router: $it") }
            parsedErr?.errorCode?.let {
                append(if (parsedErr.router != null) ", code: $it]" else " [code: $it]")
            } ?: run {
                if (parsedErr?.router != null) append("]")
            }
        }
        throw SolVeltApiException(
            statusCode = response.status.value,
            message = detail,
            router = parsedErr?.router,
            errorCode = parsedErr?.errorCode,
        )
    }

    override fun close() {
        client.close()
    }

    private companion object {
        const val FIAT_RATES_CACHE_TTL_MS = 20_000L
        const val RWA_CACHE_TTL_MS = 30_000L
    }
}
