package com.solvelt.app.core.network

import com.solvelt.app.core.cluster.ClusterConfig
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolVeltApiClientTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun fetchesLiveFiatRatesForAllSixCurrencies() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/v1/fiat/rates", request.url.encodedPath)
            assertEquals("ngn,usd,eur,gbp,php,myr", request.url.parameters["currencies"])
            respond(
                content = """
                    {
                      "currencies": ["eur", "gbp", "myr", "ngn", "php", "usd"],
                      "usdcRates": {
                        "ngn": 1376.2,
                        "usd": 1.0,
                        "eur": 0.92,
                        "gbp": 0.77,
                        "php": 58.1,
                        "myr": 4.45,
                        "ngn_24h_change": 0.12
                      },
                      "solRates": {
                        "ngn": 79688.0,
                        "usd": 57.89,
                        "eur": 53.69,
                        "gbp": 44.74,
                        "php": 3360.0,
                        "myr": 257.5
                      },
                      "cached": false,
                      "updatedAt": "2026-12-13T18:00:00.000Z",
                      "attribution": {
                        "provider": "coingecko",
                        "text": "Price data by CoinGecko",
                        "url": "https://www.coingecko.com/?utm_source=solvelt&utm_medium=referral"
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val client = SolVeltApiClient(baseUrl = "https://solvelt-proxy.oxakalabs.workers.dev", engine = engine)
        val data = client.fetchFiatRates()
        assertEquals(1376.2, data.usdcRates[FiatCurrency.NGN]!!, 0.0001)
        assertEquals(58.1, data.usdcRates[FiatCurrency.PHP]!!, 0.0001)
        assertEquals(4.45, data.usdcRates[FiatCurrency.MYR]!!, 0.0001)
        assertEquals(57.89, data.solRates[FiatCurrency.USD]!!, 0.0001)
        assertFalse(data.cached)
        client.close()
    }

    @Test
    fun fetchesLiquidTokensWithClusterQueryParam() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals("/v1/pos/liquid-tokens", request.url.encodedPath)
            assertEquals("mainnet-beta", request.url.parameters["cluster"])
            respond(
                content = """
                    {
                      "wallet": "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                      "cluster": "mainnet-beta",
                      "tokens": [
                        {
                          "mint": "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
                          "tokenType": "spl",
                          "name": "USD Coin",
                          "symbol": "USDC",
                          "decimals": 6,
                          "balance": "25.5",
                          "balanceRaw": "25500000",
                          "priceUsd": "1.0001",
                          "valueUsd": "25.5025",
                          "totalReserveInUsd": "45000000",
                          "coingeckoCoinId": "usd-coin"
                        }
                      ],
                      "cached": true,
                      "updatedAt": "2026-12-13T18:00:00.000Z"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val client = SolVeltApiClient(baseUrl = "https://solvelt-proxy.oxakalabs.workers.dev", engine = engine)
        val res = client.fetchLiquidTokens("Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU", ClusterConfig.MAINNET)
        assertEquals("mainnet-beta", res.cluster)
        assertEquals(1, res.tokens.size)
        assertEquals("25.5", res.tokens[0].balance)
        assertEquals("USDC", res.tokens[0].symbol)
        client.close()
    }

    @Test
    fun quotesExecutesAndVerifiesReceiptWithJupiterV2AndRoutesErrorsCleanly() = runBlocking {
        var stage = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/v1/pos/quote" -> {
                    stage++
                    if (stage == 1) {
                        respond(
                            content = """
                                {
                                  "invoiceId": "SV-001",
                                  "cluster": "mainnet-beta",
                                  "routeMode": "JUP_V2_EXACT_IN",
                                  "taker": "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU",
                                  "merchantInput": "merchant.skr",
                                  "merchantPubkey": "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                                  "skrDomain": "merchant.skr",
                                  "inputMint": "So11111111111111111111111111111111111111112",
                                  "outputMint": "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
                                  "inAmountAtomic": "105130000",
                                  "expectedUsdcAtomic": "10250000",
                                  "minGuaranteedUsdcAtomic": "10100000",
                                  "unsignedTxBase64": "AQABTopUpTx==",
                                  "lastValidBlockHeight": "300000000",
                                  "requestId": "req-2",
                                  "router": "metis",
                                  "priceImpactPct": -0.03,
                                  "topUpRequoted": true
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond(
                            content = """
                                {
                                  "error": "Insufficient balance to fund the swap",
                                  "router": "jupiterz",
                                  "errorCode": 1
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.UnprocessableEntity,
                            headers = jsonHeaders,
                        )
                    }
                }
                "/v1/pos/execute" -> respond(
                    content = """
                        {
                          "signature": "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW",
                          "explorerUrl": "https://explorer.solana.com/tx/5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW",
                          "routeMode": "JUP_V2_EXACT_IN",
                          "cluster": "mainnet-beta",
                          "slot": "310000",
                          "totalOutputAmount": "10150000"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/v1/pos/verify-receipt" -> respond(
                    content = """
                        {
                          "status": "PAID",
                          "receivedAtomic": "10150000",
                          "shortfallAtomic": "0",
                          "slot": 310000,
                          "confirmedAt": "2026-12-13T18:05:00.000Z",
                          "explorerUrl": "https://explorer.solana.com/tx/5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val client = SolVeltApiClient(baseUrl = "https://solvelt-proxy.oxakalabs.workers.dev", engine = engine)
        val quote = client.requestPosQuote(
            PosQuoteRequestDto(
                invoiceId = "SV-001",
                taker = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU",
                merchantInput = "merchant.skr",
                targetUsdcAtomic = "10000000",
                inputMint = "So11111111111111111111111111111111111111112",
                cluster = "mainnet-beta",
            ),
        )
        assertEquals(RouteMode.JUP_V2_EXACT_IN, quote.routeMode)
        assertEquals("merchant.skr", quote.skrDomain)
        assertEquals("10100000", quote.minGuaranteedUsdcAtomic)
        assertTrue(quote.topUpRequoted)

        val exec = client.executePosPayment(
            PosExecuteRequestDto(
                signedTxBase64 = "AQABSigned==",
                requestId = quote.requestId,
                routeMode = RouteMode.JUP_V2_EXACT_IN,
                cluster = "mainnet-beta",
            ),
        )
        assertEquals(RouteMode.JUP_V2_EXACT_IN, exec.routeMode)
        assertNull(exec.slot?.let { if (it.isBlank()) "" else null })

        val receipt = client.verifyReceipt(
            VerifyReceiptRequestDto(
                signature = exec.signature,
                merchantPubkey = quote.merchantPubkey,
                expectedMint = quote.outputMint,
                minExpectedAtomic = quote.minGuaranteedUsdcAtomic,
                cluster = "mainnet-beta",
            ),
        )
        assertEquals(VerifyReceiptStatus.PAID, receipt.status)
        assertEquals("10150000", receipt.receivedAtomic)
        assertEquals("0", receipt.shortfallAtomic)
        assertEquals(310000L, receipt.slot)

        val err = runCatching {
            client.requestPosQuote(
                PosQuoteRequestDto(
                    taker = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU",
                    merchantInput = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                    targetUsdcAtomic = "10000000",
                    cluster = "mainnet-beta",
                ),
            )
        }.exceptionOrNull() as? SolVeltApiException
        assertEquals(422, err?.statusCode)
        assertEquals("jupiterz", err?.router)
        assertEquals(1, err?.errorCode)
        client.close()
    }

    @Test
    fun fetchesVerifiedRwaAndDangerXrayReportsPlusQuickBuyQuote() = runBlocking {
        val nvdaxMint = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh"
        val dangerMint = "5qPbSaTb4FQCT7dMyRUW2K3PRsN1XRxoRGz2sRCHGvq9"
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/v1/token/$nvdaxMint/xray" -> respond(
                    content = """
                        {
                          "mint": "$nvdaxMint",
                          "network": "solana",
                          "verdict": "VERIFIED_RWA",
                          "riskScore": 0,
                          "disclaimer": "Risk Indicators (Not Financial Advice)",
                          "rwaAuthorityExplainer": "NVDAx is issued by xStocks with regulated Mint and Freeze authorities.",
                          "token": { "name": "NVIDIA xStock", "symbol": "NVDAx", "decimals": 8, "gtScore": 79.22 },
                          "market": { "priceUsd": "127.99", "totalReserveInUsd": "4037011.6", "uniqueTraders24hTopPool": 1881 },
                          "security": { "mintAuthority": "yes", "freezeAuthority": "yes", "mintAuthorityEnabled": true, "freezeAuthorityEnabled": true, "authoritiesExempted": true },
                          "rwaVerification": { "verified": true, "badge": "VERIFIED RWA ISSUER", "issuerName": "xStocks" },
                          "holders": { "count": 238740, "distributionPercentage": { "top_10": "66.7105" } },
                          "trades": { "totalChecked": 100, "anomalousCount": 0, "anomalousPct": 0.0 },
                          "indicators": [{ "code": "VERIFIED_RWA_ISSUER", "severity": "info", "message": "Exempt from rug penalties." }]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/v1/token/$dangerMint/xray" -> respond(
                    content = """
                        {
                          "mint": "$dangerMint",
                          "verdict": "DANGER",
                          "riskScore": 60,
                          "disclaimer": "Risk Indicators (Not Financial Advice)",
                          "token": { "name": "Official GTAVI", "symbol": "GTAVI", "decimals": 6, "gtScore": 29.1 },
                          "market": { "priceUsd": "0.18", "totalReserveInUsd": "2.78", "uniqueTraders24hTopPool": 47 },
                          "security": { "mintAuthorityEnabled": false, "freezeAuthorityEnabled": false, "authoritiesExempted": false },
                          "rwaVerification": { "verified": false },
                          "holders": { "count": 31, "distributionPercentage": { "top_10": 97.68 } },
                          "trades": { "totalChecked": 100, "anomalousCount": 0, "anomalousPct": 0.0 },
                          "indicators": [{ "code": "CRITICAL_LOW_LIQUIDITY", "severity": "high", "message": "Pool liquidity is very low ($3)." }]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/v1/swap/quote" -> respond(
                    content = """
                        {
                          "inputMint": "${ClusterConfig.MAINNET.usdcMint}",
                          "outputMint": "$nvdaxMint",
                          "inAmountAtomic": "5000000",
                          "expectedOutAtomic": "3906500",
                          "minOutAtomic": "3867435",
                          "slippageBps": 100,
                          "priceImpactPct": -0.04,
                          "router": "metis",
                          "unsignedTxBase64": null,
                          "requestId": "req-qb-1",
                          "previewOnly": true
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val client = SolVeltApiClient(baseUrl = "https://solvelt-proxy.oxakalabs.workers.dev", engine = engine)
        val rwa = client.fetchTokenXray(nvdaxMint)
        assertEquals(XrayVerdict.VERIFIED_RWA, rwa.verdict)
        assertEquals("xStocks", rwa.rwaVerification.issuerName)
        assertTrue(rwa.security.authoritiesExempted)
        assertEquals(66.7105, rwa.holders.top10HolderPct()!!, 0.0001)

        val danger = client.fetchTokenXray(dangerMint)
        assertEquals(XrayVerdict.DANGER, danger.verdict)
        assertEquals(60, danger.riskScore)
        assertEquals(97.68, danger.holders.top10HolderPct()!!, 0.0001)

        val qb = client.requestQuickBuyQuote(
            QuickBuyQuoteRequestDto(
                inputMint = ClusterConfig.MAINNET.usdcMint,
                outputMint = nvdaxMint,
                inAmountAtomic = "5000000",
                slippageBps = 100,
            ),
        )
        assertEquals(100, qb.slippageBps)
        assertEquals("3867435", qb.minOutAtomic)
        assertTrue(qb.previewOnly)
        client.close()
    }

    @Test
    fun fetchesWalletPulseAndChecksSeekerGenesisTokenWithFlexiblePnlAnd429() = runBlocking {
        val walletAddr = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
        val rwaMint = "XsDoVfqeBukxuZHWhdvWHBhgEHjGNst4MLodqsJHzoB"
        val emptyWallet = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
        val rateLimitedWallet = "11111111111111111111111111111112"

        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/v1/wallet/$walletAddr/pulse" -> respond(
                    content = """
                        {
                          "walletAddress": "$walletAddr",
                          "network": "solana",
                          "totalValueUsd": "1240.55",
                          "totalHoldings": 2,
                          "pnl": {
                            "available": true,
                            "totalRealizedPnlUsd": 45.10,
                            "totalUnrealizedPnlUsd": "-12.50"
                          },
                          "holdings": [
                            {
                              "network": "solana",
                              "mint": "So11111111111111111111111111111111111111112",
                              "tokenType": "native",
                              "name": "Solana",
                              "symbol": "SOL",
                              "decimals": 9,
                              "balance": "10",
                              "priceUsd": "120.0",
                              "valueUsd": "1200.0",
                              "h24PriceChangePercentage": "4.25"
                            }
                          ],
                          "skrHandle": "solvelt.skr",
                          "topCryptoMover": {
                            "mint": "So11111111111111111111111111111111111111112",
                            "symbol": "SOL",
                            "name": "Solana",
                            "change24hPct": 4.25,
                            "priceUsd": "120.0",
                            "valueUsd": "1200.0"
                          },
                          "topRwaMover": {
                            "id": "tesla-xstock",
                            "symbol": "TSLAX",
                            "name": "Tesla xStock",
                            "assetType": "stock",
                            "currentPriceUsd": 298.40,
                            "change24hPct": 2.15,
                            "mint": "$rwaMint"
                          },
                          "catalyst": {
                            "title": "Solana Spot Volume Climbs",
                            "oneLiner": "Solana DEX settlement volume leads Layer-1 networks over 24h.",
                            "relatedCoinIds": ["solana"],
                            "postedAt": "2026-12-13T18:00:00Z"
                          },
                          "cached": false,
                          "updatedAt": "2026-12-13T18:10:00.000Z"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/v1/wallet/$emptyWallet/pulse" -> respond(
                    content = """
                        {
                          "walletAddress": "$emptyWallet",
                          "network": "solana",
                          "totalValueUsd": 0,
                          "totalHoldings": 0,
                          "pnl": {
                            "available": true,
                            "totalRealizedPnlUsd": 0,
                            "totalUnrealizedPnlUsd": 0
                          },
                          "holdings": [],
                          "skrHandle": null,
                          "topCryptoMover": null,
                          "topRwaMover": null,
                          "catalyst": null,
                          "cached": false,
                          "updatedAt": "2026-12-13T18:10:00.000Z"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/v1/wallet/$rateLimitedWallet/pulse" -> respond(
                    content = """{ "error": "Rate limit exceeded" }""",
                    status = HttpStatusCode.TooManyRequests,
                    headers = jsonHeaders,
                )
                "/v1/identity/check-sgt" -> {
                    val queried = request.url.parameters["wallet"]
                    if (queried == walletAddr) {
                        respond(
                            content = """{ "wallet": "$walletAddr", "hasSgt": true, "mintCount": 1 }""",
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond(
                            content = """{ "wallet": "$queried", "hasSgt": false, "mintCount": 0 }""",
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    }
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val client = SolVeltApiClient(baseUrl = "https://solvelt-proxy.oxakalabs.workers.dev", engine = engine)

        val pulse = client.fetchWalletPulse(walletAddr)
        assertEquals("solvelt.skr", pulse.skrHandle)
        assertEquals(1240.55, pulse.totalUsd()!!, 0.001)
        assertEquals(45.10, pulse.pnl.realizedUsd()!!, 0.001)
        assertEquals(-12.50, pulse.pnl.unrealizedUsd()!!, 0.001)
        assertEquals(rwaMint, pulse.topRwaMover?.mint)
        assertEquals("SOL", pulse.topCryptoMover?.symbol)

        val emptyPulse = client.fetchWalletPulse(emptyWallet)
        assertEquals(0.0, emptyPulse.totalUsd()!!, 0.001)
        assertEquals(0, emptyPulse.totalHoldings)
        assertNull(emptyPulse.skrHandle)

        val rateLimitErr = runCatching {
            client.fetchWalletPulse(rateLimitedWallet)
        }.exceptionOrNull() as? SolVeltApiException
        assertEquals(429, rateLimitErr?.statusCode)

        val sgtTrue = client.checkSeekerGenesisToken(walletAddr)
        assertTrue(sgtTrue.hasSgt)
        assertEquals(1, sgtTrue.mintCount)

        val sgtFalse = client.checkSeekerGenesisToken(emptyWallet)
        assertFalse(sgtFalse.hasSgt)
        assertEquals(0, sgtFalse.mintCount)

        client.close()
    }

    @Test
    fun `fetchTokenXray decodes sparkline24h and priceChange24hPct and fetchSolanaRwaMarkets decodes live RWAs`() = runBlocking {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/v1/token/Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh/xray") -> {
                    respond(
                        content = """
                        {
                          "mint": "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh",
                          "verdict": "VERIFIED_RWA",
                          "riskScore": 12,
                          "disclaimer": "Risk Indicators (Not Financial Advice)",
                          "token": { "name": "NVIDIA xStock", "symbol": "NVDAx", "decimals": 8, "gtScore": 82.5 },
                          "market": {
                            "priceUsd": "128.75",
                            "totalReserveInUsd": "4200000",
                            "uniqueTraders24hTopPool": 520,
                            "topPoolAddress": "49iMatQtoyabsYAQc8GafVq6aeBFVDxSRH44oiatyyw6",
                            "priceChange24hPct": -0.47,
                            "sparkline24h": [129.35, 128.90, 128.75]
                          },
                          "security": { "mintAuthority": "yes", "freezeAuthority": "yes", "mintAuthorityEnabled": true, "freezeAuthorityEnabled": true, "authoritiesExempted": true },
                          "rwaVerification": { "verified": true, "issuerName": "xStocks" }
                        }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                path.endsWith("/v1/rwas/solana") -> {
                    respond(
                        content = """
                        {
                          "updatedAt": "2026-12-14T00:00:00Z",
                          "cached": false,
                          "count": 1,
                          "items": [
                            {
                              "mint": "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh",
                              "coinId": "nvidia-xstock",
                              "symbol": "nvdax",
                              "name": "NVIDIA xStock",
                              "rwaId": "nvidia",
                              "rwaSymbol": "NVDA",
                              "rwaName": "NVIDIA",
                              "assetType": "stock",
                              "issuerName": "xStocks",
                              "priceUsd": 128.25,
                              "priceChange24hPct": 2.15
                            }
                          ]
                        }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> error("Unexpected path: $path")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        try {
            val xray = api.fetchTokenXray("Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh")
            assertEquals("49iMatQtoyabsYAQc8GafVq6aeBFVDxSRH44oiatyyw6", xray.market.topPoolAddress)
            assertEquals(-0.47, xray.market.priceChange24hPct ?: 0.0, 1e-6)
            assertEquals(listOf(129.35, 128.90, 128.75), xray.market.sparkline24h)

            val rwas = api.fetchSolanaRwaMarkets()
            assertEquals(1, rwas.count)
            assertEquals("nvdax", rwas.items.first().symbol)
            assertEquals("xStocks", rwas.items.first().issuerName)
            assertEquals(128.25, rwas.items.first().priceUsd ?: 0.0, 1e-6)
            assertEquals(2.15, rwas.items.first().priceChange24hPct ?: 0.0, 1e-6)
        } finally {
            api.close()
        }
    }

    @Test
    fun `auth signup signin wallet siws and merchant profile update send expected payloads and bearer token`() = runBlocking {
        val sampleUserJson = """
            {
              "id": "usr-42",
              "email": "ada@kopako.ng",
              "walletAddress": "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
              "authProvider": "both",
              "hasPassword": true,
              "accountRole": "both",
              "fullName": "Ada Okafor",
              "displayHandle": "@ada",
              "phone": "+2348011122233",
              "country": "Nigeria",
              "preferredCurrency": "ngn",
              "onboardingCompleted": true,
              "createdAt": "2026-12-14T00:00:00Z",
              "updatedAt": "2026-12-14T00:00:00Z"
            }
        """.trimIndent()
        val sampleMerchantJson = """
            {
              "userId": "usr-42",
              "businessName": "Kopa Roasters",
              "businessCategory": "Cafe & Restaurant",
              "businessAddress": "14 Admiralty Way",
              "businessEmail": "pay@kopako.ng",
              "businessPhone": "+2348099988877",
              "taxId": "RC-994411",
              "taxRateBps": 750,
              "taxLabel": "VAT",
              "invoicePrefix": "KOPA",
              "defaultCurrency": "ngn",
              "receivingWallet": "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
              "receiptFooter": "Roasted fresh daily!",
              "logoBase64": "",
              "isRegistered": true,
              "createdAt": "2026-12-14T00:00:00Z",
              "updatedAt": "2026-12-14T00:00:00Z"
            }
        """.trimIndent()

        var seenMerchantPutAuth: String? = null
        var seenWalletVerifyBody = ""
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val bodyText = (request.body as? OutgoingContent.ByteArrayContent)
                ?.bytes()
                ?.decodeToString()
                .orEmpty()
            when {
                path == "/v1/auth/signup" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertTrue(bodyText.contains("\"email\":\"ada@kopako.ng\""))
                    assertTrue(bodyText.contains("\"password\":\"supersecret1\""))
                    respond(
                        content = """{"token":"tok_signup","expiresAt":"2027-01-01T00:00:00Z","isNewUser":true,"user":$sampleUserJson,"merchant":$sampleMerchantJson}""",
                        status = HttpStatusCode.Created,
                        headers = jsonHeaders,
                    )
                }
                path == "/v1/auth/signin" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertTrue(bodyText.contains("\"email\":\"ada@kopako.ng\""))
                    respond(
                        content = """{"token":"tok_signin","expiresAt":"2027-01-01T00:00:00Z","isNewUser":false,"user":$sampleUserJson,"merchant":$sampleMerchantJson}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                path == "/v1/auth/wallet/nonce" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertTrue(bodyText.contains("\"walletAddress\":\"Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU\""))
                    respond(
                        content = """{"nonce":"nonce-abc-123","domain":"solvelt.app","uri":"https://solvelt.app","statement":"Sign in to SolVelt","issuedAt":"2026-12-14T00:00:00Z","expirationTime":"2026-12-14T00:10:00Z","message":"Sign in to SolVelt\nNonce: nonce-abc-123"}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                path == "/v1/auth/wallet/verify" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    seenWalletVerifyBody = bodyText
                    respond(
                        content = """{"token":"tok_siws","expiresAt":"2027-01-01T00:00:00Z","isNewUser":false,"user":$sampleUserJson,"merchant":$sampleMerchantJson}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                path == "/v1/profile/merchant" -> {
                    assertEquals(HttpMethod.Put, request.method)
                    seenMerchantPutAuth = request.headers[HttpHeaders.Authorization]
                    assertTrue(bodyText.contains("\"taxRateBps\":750"))
                    assertTrue(bodyText.contains("\"invoicePrefix\":\"KOPA\""))
                    respond(
                        content = """{"user":$sampleUserJson,"merchant":$sampleMerchantJson}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected request: ${request.method} $path")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        try {
            val signedUp = api.signUpWithEmail(
                EmailSignUpRequestDto(
                    email = "ada@kopako.ng",
                    password = "supersecret1",
                    fullName = "Ada Okafor",
                ),
            )
            assertEquals("tok_signup", signedUp.token)
            assertTrue(signedUp.isNewUser)
            assertEquals("Ada Okafor", signedUp.user.fullName)

            val signedIn = api.signInWithEmail(
                EmailSignInRequestDto(
                    email = "ada@kopako.ng",
                    password = "supersecret1",
                ),
            )
            assertEquals("tok_signin", signedIn.token)
            assertFalse(signedIn.isNewUser)

            val nonce = api.requestWalletNonce("Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU")
            assertEquals("nonce-abc-123", nonce.nonce)

            val walletSession = api.verifyWalletSignIn(
                request = WalletVerifyRequestDto(
                    walletAddress = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                    nonce = nonce.nonce,
                    signedMessageBase64 = "c2lnbmVk",
                    signatureBase64 = "c2ln",
                ),
            )
            assertEquals("tok_siws", walletSession.token)
            assertTrue(seenWalletVerifyBody.contains("\"nonce\":\"nonce-abc-123\""))

            val updated = api.updateMerchantProfile(
                bearerToken = walletSession.token,
                request = UpdateMerchantProfileRequestDto(
                    businessName = "Kopa Roasters",
                    businessCategory = "Cafe & Restaurant",
                    businessAddress = "14 Admiralty Way",
                    businessEmail = "pay@kopako.ng",
                    businessPhone = "+2348099988877",
                    taxId = "RC-994411",
                    taxRateBps = 750,
                    taxLabel = "VAT",
                    invoicePrefix = "KOPA",
                    defaultCurrency = "ngn",
                    receivingWallet = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                    receiptFooter = "Roasted fresh daily!",
                    logoBase64 = "",
                    isRegistered = true,
                    completeOnboarding = true,
                ),
            )
            assertEquals("Bearer tok_siws", seenMerchantPutAuth)
            assertEquals(750, updated.merchant.taxRateBps)
            assertEquals("KOPA", updated.merchant.invoicePrefix)
        } finally {
            api.close()
        }
    }

    @Test
    fun `executePosPayment and verifyReceipt forward optional fields and decode REPLAYED`() = runBlocking {
        var executeBody = ""
        var verifyBody = ""
        val sig = "5verv8NMvzbJMEkV8xnrLkEaWRtSz9CosKDYjCJjBRnbJLgp8uirBgmQpjKhoR4tjF3ZpRzrFmBV6UjKdiSZkQUW"
        val engine = MockEngine { request ->
            val bodyText = (request.body as? OutgoingContent.ByteArrayContent)
                ?.bytes()
                ?.decodeToString()
                .orEmpty()
            when (request.url.encodedPath) {
                "/v1/pos/execute" -> {
                    executeBody = bodyText
                    respond(
                        content = """
                            {
                              "signature": "$sig",
                              "explorerUrl": "https://explorer.solana.com/tx/$sig",
                              "routeMode": "JUP_V2_EXACT_IN",
                              "cluster": "mainnet-beta"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/v1/pos/verify-receipt" -> {
                    verifyBody = bodyText
                    respond(
                        content = """
                            {
                              "status": "REPLAYED",
                              "receivedAtomic": "10000000",
                              "shortfallAtomic": "0",
                              "slot": 310001,
                              "confirmedAt": "2026-12-27T14:00:00.000Z",
                              "explorerUrl": "https://explorer.solana.com/tx/$sig",
                              "reason": "Transaction signature was already claimed for invoice SV-100",
                              "claimedInvoiceId": "SV-100"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        try {
            api.executePosPayment(
                PosExecuteRequestDto(
                    signedTxBase64 = "AQABSigned==",
                    requestId = "req-9",
                    routeMode = RouteMode.JUP_V2_EXACT_IN,
                    cluster = "mainnet-beta",
                    lastValidBlockHeight = "300000500",
                ),
            )
            assertTrue(executeBody.contains("\"lastValidBlockHeight\":\"300000500\""))

            val receipt = api.verifyReceipt(
                VerifyReceiptRequestDto(
                    signature = sig,
                    merchantPubkey = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                    expectedMint = ClusterConfig.MAINNET.usdcMint,
                    minExpectedAtomic = "10000000",
                    cluster = "mainnet-beta",
                    invoiceId = "SV-101",
                    createdAfterEpochSec = 1_760_000_000L,
                ),
            )
            assertTrue(verifyBody.contains("\"invoiceId\":\"SV-101\""))
            assertTrue(verifyBody.contains("\"createdAfterEpochSec\":1760000000"))
            assertEquals(VerifyReceiptStatus.REPLAYED, receipt.status)
            assertEquals("SV-100", receipt.claimedInvoiceId)
            assertEquals("Transaction signature was already claimed for invoice SV-100", receipt.reason)
        } finally {
            api.close()
        }
    }

    @Test
    fun `findIncomingPayment and searchSolanaTokens match locked contract`() = runBlocking {
        val sig = "4sGjMW1sUnHzSxGspuhpqLDx6wiyjNtZAMdL4VZHirAn"
        val merchant = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
        var findCall = 0
        var seenFindBody = ""
        val engine = MockEngine { request ->
            val bodyText = (request.body as? OutgoingContent.ByteArrayContent)
                ?.bytes()
                ?.decodeToString()
                .orEmpty()
            when (request.url.encodedPath) {
                "/v1/pos/find-payment" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    findCall++
                    seenFindBody = bodyText
                    if (findCall == 1) {
                        respond(
                            content = """
                                {
                                  "found": true,
                                  "signature": "$sig",
                                  "receipt": {
                                    "status": "PAID",
                                    "receivedAtomic": "5000000",
                                    "shortfallAtomic": "0",
                                    "slot": 888,
                                    "confirmedAt": "2026-12-27T14:05:00.000Z",
                                    "explorerUrl": "https://explorer.solana.com/tx/$sig"
                                  }
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond(
                            content = """{ "found": false, "signature": null, "receipt": null }""",
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    }
                }
                "/v1/token/search" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertEquals("NVDAx", request.url.parameters["q"])
                    respond(
                        content = """
                            {
                              "query": "NVDAx",
                              "results": [
                                {
                                  "mint": "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh",
                                  "symbol": "NVDAx",
                                  "name": "NVIDIA xStock",
                                  "priceUsd": "128.40",
                                  "reserveUsd": "4200000.0",
                                  "imageUrl": "https://assets.example/nvdax.png",
                                  "isVerifiedRwa": true,
                                  "issuerName": "xStocks"
                                }
                              ],
                              "attribution": [
                                {
                                  "provider": "geckoterminal",
                                  "text": "On-chain data by GeckoTerminal",
                                  "url": "https://www.geckoterminal.com/?utm_source=solvelt&utm_medium=referral"
                                }
                              ]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected request: ${request.method} ${request.url.encodedPath}")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        try {
            val found = api.findIncomingPayment(
                FindPaymentRequestDto(
                    merchantPubkey = merchant,
                    expectedMint = ClusterConfig.MAINNET.usdcMint,
                    minExpectedAtomic = "5000000",
                    invoiceId = "SV-200",
                    createdAfterEpochSec = 1_760_000_100L,
                    cluster = "mainnet-beta",
                ),
            )
            assertTrue(seenFindBody.contains("\"invoiceId\":\"SV-200\""))
            assertTrue(found.found)
            assertEquals(sig, found.signature)
            assertEquals(VerifyReceiptStatus.PAID, found.receipt?.status)

            val notFound = api.findIncomingPayment(
                FindPaymentRequestDto(
                    merchantPubkey = merchant,
                    minExpectedAtomic = "5000000",
                ),
            )
            assertFalse(notFound.found)
            assertNull(notFound.signature)
            assertNull(notFound.receipt)

            val search = api.searchSolanaTokens("  NVDAx  ")
            assertEquals("NVDAx", search.query)
            assertEquals(1, search.results.size)
            assertTrue(search.results[0].isVerifiedRwa)
            assertEquals("xStocks", search.results[0].issuerName)
            assertEquals("geckoterminal", search.attribution.first().provider)
        } finally {
            api.close()
        }
    }

    @Test
    fun `cloud receipts CRUD sends bearer token and round-trips all fields`() = runBlocking {
        val sampleReceipt = CloudReceiptDto(
            invoiceId = "KOPA-007",
            cluster = "mainnet-beta",
            fiatDisplay = "₦10,750",
            subtotalFiatDisplay = "₦10,000",
            taxLabel = "VAT",
            taxRateBps = 750,
            taxFiatDisplay = "₦750",
            receivedDisplay = "7.81 USDC",
            receivedUsdcEquivalent = 7.81,
            settlementSymbol = "USDC",
            receivedAtomic = "7810000",
            merchantLabel = "Kopa Roasters",
            merchantPubkey = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
            signature = "sig_cloud_007",
            explorerUrl = "https://explorer.solana.com/tx/sig_cloud_007",
            slot = 445566L,
            tipPercent = 10,
            splitCount = 2,
            itemNote = "2x Flat White",
            verifiedAtEpochMs = 1_760_000_500_000L,
        )
        var seenSaveBody = ""
        val seenAuths = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seenAuths.add(request.headers[HttpHeaders.Authorization])
            val bodyText = (request.body as? OutgoingContent.ByteArrayContent)
                ?.bytes()
                ?.decodeToString()
                .orEmpty()
            when {
                request.method == HttpMethod.Get && request.url.encodedPath == "/v1/receipts" -> respond(
                    content = """
                        {
                          "receipts": [
                            {
                              "invoiceId": "KOPA-007",
                              "cluster": "mainnet-beta",
                              "fiatDisplay": "₦10,750",
                              "subtotalFiatDisplay": "₦10,000",
                              "taxLabel": "VAT",
                              "taxRateBps": 750,
                              "taxFiatDisplay": "₦750",
                              "receivedDisplay": "7.81 USDC",
                              "receivedUsdcEquivalent": 7.81,
                              "settlementSymbol": "USDC",
                              "receivedAtomic": "7810000",
                              "merchantLabel": "Kopa Roasters",
                              "merchantPubkey": "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                              "signature": "sig_cloud_007",
                              "explorerUrl": "https://explorer.solana.com/tx/sig_cloud_007",
                              "slot": 445566,
                              "tipPercent": 10,
                              "splitCount": 2,
                              "itemNote": "2x Flat White",
                              "verifiedAtEpochMs": 1760000500000
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                request.method == HttpMethod.Post && request.url.encodedPath == "/v1/receipts" -> {
                    seenSaveBody = bodyText
                    respond(
                        content = """
                            {
                              "ok": true,
                              "receipt": {
                                "invoiceId": "KOPA-007",
                                "cluster": "mainnet-beta",
                                "fiatDisplay": "₦10,750",
                                "subtotalFiatDisplay": "₦10,000",
                                "taxLabel": "VAT",
                                "taxRateBps": 750,
                                "taxFiatDisplay": "₦750",
                                "receivedDisplay": "7.81 USDC",
                                "receivedUsdcEquivalent": 7.81,
                                "settlementSymbol": "USDC",
                                "receivedAtomic": "7810000",
                                "merchantLabel": "Kopa Roasters",
                                "merchantPubkey": "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
                                "signature": "sig_cloud_007",
                                "explorerUrl": "https://explorer.solana.com/tx/sig_cloud_007",
                                "slot": 445566,
                                "tipPercent": 10,
                                "splitCount": 2,
                                "itemNote": "2x Flat White",
                                "verifiedAtEpochMs": 1760000500000
                              }
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                request.method == HttpMethod.Delete && request.url.encodedPath == "/v1/receipts/sig_cloud_007" -> respond(
                    content = """{ "ok": true }""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                else -> error("Unexpected request: ${request.method} ${request.url.encodedPath}")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        try {
            val saved = api.saveCloudReceipt("tok_merchant", sampleReceipt)
            assertTrue(saved.ok)
            assertEquals(sampleReceipt, saved.receipt)
            assertTrue(seenSaveBody.contains("\"verifiedAtEpochMs\":1760000500000"))
            assertTrue(seenSaveBody.contains("\"itemNote\":\"2x Flat White\""))

            val list = api.fetchCloudReceipts("tok_merchant")
            assertEquals(listOf(sampleReceipt), list.receipts)

            val deleted = api.deleteCloudReceipt("tok_merchant", "sig_cloud_007")
            assertTrue(deleted.ok)
            assertEquals(listOf("Bearer tok_merchant", "Bearer tok_merchant", "Bearer tok_merchant"), seenAuths)
        } finally {
            api.close()
        }
    }

    @Test
    fun `fiat rates and rwa markets use TTL cache with sorted keys and forceRefresh bypass`() = runBlocking {
        var fakeTimeMs = 1_000L
        var fiatCalls = 0
        var rwaCalls = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/v1/fiat/rates" -> {
                    fiatCalls++
                    val ngn = 1300.0 + fiatCalls
                    respond(
                        content = """
                            {
                              "currencies": ["ngn", "usd"],
                              "usdcRates": { "ngn": $ngn, "usd": 1.0 },
                              "solRates": { "ngn": 90000.0, "usd": 69.0 },
                              "cached": false,
                              "updatedAt": "2026-12-27T14:00:00.000Z"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/v1/rwas/solana" -> {
                    rwaCalls++
                    respond(
                        content = """
                            {
                              "updatedAt": "2026-12-27T14:00:0$rwaCalls.000Z",
                              "cached": false,
                              "count": $rwaCalls,
                              "items": []
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        api.nowMs = { fakeTimeMs }
        try {
            val firstFiat = api.fetchFiatRates(listOf(FiatCurrency.USD, FiatCurrency.NGN))
            assertEquals(1, fiatCalls)
            assertEquals(1301.0, firstFiat.usdcRates[FiatCurrency.NGN]!!, 0.0001)

            // Different order hits same sorted cache key within 20s TTL
            fakeTimeMs += 19_999L
            val cachedFiat = api.fetchFiatRates(listOf(FiatCurrency.NGN, FiatCurrency.USD))
            assertEquals(1, fiatCalls)
            assertEquals(1301.0, cachedFiat.usdcRates[FiatCurrency.NGN]!!, 0.0001)

            // forceRefresh bypasses cache
            val forcedFiat = api.fetchFiatRates(listOf(FiatCurrency.NGN, FiatCurrency.USD), forceRefresh = true)
            assertEquals(2, fiatCalls)
            assertEquals(1302.0, forcedFiat.usdcRates[FiatCurrency.NGN]!!, 0.0001)

            // After 20s TTL expires, fetches again
            fakeTimeMs += 20_000L
            val expiredFiat = api.fetchFiatRates(listOf(FiatCurrency.NGN, FiatCurrency.USD))
            assertEquals(3, fiatCalls)
            assertEquals(1303.0, expiredFiat.usdcRates[FiatCurrency.NGN]!!, 0.0001)

            val firstRwa = api.fetchSolanaRwaMarkets()
            assertEquals(1, rwaCalls)
            assertEquals(1, firstRwa.count)

            fakeTimeMs += 29_999L
            val cachedRwa = api.fetchSolanaRwaMarkets()
            assertEquals(1, rwaCalls)
            assertEquals(1, cachedRwa.count)

            val forcedRwa = api.fetchSolanaRwaMarkets(forceRefresh = true)
            assertEquals(2, rwaCalls)
            assertEquals(2, forcedRwa.count)

            fakeTimeMs += 30_000L
            val expiredRwa = api.fetchSolanaRwaMarkets()
            assertEquals(3, rwaCalls)
            assertEquals(3, expiredRwa.count)
        } finally {
            api.close()
        }
    }

    @Test
    fun `devnet liquid tokens decode h24PriceChangePercentage and profile envelopes decode wallets and preferences`() = runBlocking {
        val devWallet = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/v1/pos/liquid-tokens" -> respond(
                    content = """
                        {
                          "wallet": "$devWallet",
                          "cluster": "devnet",
                          "tokens": [
                            {
                              "mint": "So11111111111111111111111111111111111111112",
                              "tokenType": "native",
                              "name": "Solana",
                              "symbol": "SOL",
                              "decimals": 9,
                              "balance": "1.5",
                              "priceUsd": "150.0",
                              "valueUsd": "225.0",
                              "h24PriceChangePercentage": "5.42"
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/v1/profile/me" -> {
                    assertEquals("Bearer tok_prof", request.headers[HttpHeaders.Authorization])
                    respond(
                        content = """
                            {
                              "user": { "id": "u-1", "accountRole": "both", "fullName": "Ada" },
                              "merchant": { "userId": "u-1", "businessName": "Ada Studio", "merchantTier": "personal", "isRegistered": true },
                              "wallets": [
                                { "id": "w-1", "cluster": "devnet", "address": "$devWallet", "label": "Primary", "isActive": true }
                              ],
                              "preferences": {
                                "defaultCurrency": "usd",
                                "defaultSlippageBps": 200,
                                "autoWatchPayments": false,
                                "cloudReceiptsEnabled": true,
                                "requireConfirmHighValue": true,
                                "hideBalancesByDefault": true,
                                "soundboxEnabled": false,
                                "notifyPaymentConfirmed": true,
                                "notifyFraudAlerts": true,
                                "notifyWatchlistMovers": false,
                                "notifySecurityAlerts": true
                              }
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        try {
            val tokens = api.fetchLiquidTokens(devWallet, ClusterConfig.DEVNET)
            assertEquals("5.42", tokens.tokens.single().h24PriceChangePercentage)

            val profile = api.fetchMyProfile("tok_prof")
            assertEquals("personal", profile.merchant.merchantTier)
            assertEquals(1, profile.wallets.size)
            assertEquals("Primary", profile.wallets.single().label)
            assertEquals("usd", profile.preferences.defaultCurrency)
            assertEquals(200, profile.preferences.defaultSlippageBps)
            assertFalse(profile.preferences.autoWatchPayments)
            assertTrue(profile.preferences.hideBalancesByDefault)
            assertFalse(profile.preferences.notifyWatchlistMovers)
        } finally {
            api.close()
        }
    }

    @Test
    fun `multi-wallet preferences sessions and logout-others endpoints match proxy contract`() = runBlocking {
        val seenMethods = mutableListOf<String>()
        var addWalletBody = ""
        var prefsBody = ""
        var merchantBody = ""
        val engine = MockEngine { request ->
            assertEquals("Bearer tok_xyz", request.headers[HttpHeaders.Authorization])
            val bodyText = (request.body as? OutgoingContent.ByteArrayContent)
                ?.bytes()
                ?.decodeToString()
                .orEmpty()
            seenMethods.add("${request.method.value} ${request.url.encodedPath}")
            when {
                request.method == HttpMethod.Get && request.url.encodedPath == "/v1/profile/wallets" -> respond(
                    content = """{"wallets":[{"id":"w-1","cluster":"devnet","address":"addr1","label":"Dev","isActive":true}]}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                request.method == HttpMethod.Post && request.url.encodedPath == "/v1/profile/wallets" -> {
                    addWalletBody = bodyText
                    respond(
                        content = """{"wallets":[{"id":"w-2","cluster":"mainnet-beta","address":"addr2","label":"Vault","isActive":true}]}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                request.method == HttpMethod.Put && request.url.encodedPath == "/v1/profile/wallets/w-2/active" -> respond(
                    content = """{"wallets":[{"id":"w-2","cluster":"mainnet-beta","address":"addr2","label":"Vault","isActive":true}]}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                request.method == HttpMethod.Delete && request.url.encodedPath == "/v1/profile/wallets/w-2" -> respond(
                    content = """{"wallets":[]}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                request.method == HttpMethod.Put && request.url.encodedPath == "/v1/profile/preferences" -> {
                    prefsBody = bodyText
                    respond(
                        content = """{"preferences":{"defaultCurrency":"gbp","defaultSlippageBps":75,"soundboxEnabled":false}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                request.method == HttpMethod.Get && request.url.encodedPath == "/v1/profile/sessions" -> respond(
                    content = """{"sessions":[{"id":"s-1","deviceLabel":"Seeker","createdAt":"2026-12-29T00:00:00Z","expiresAt":"2027-01-29T00:00:00Z","isCurrent":true}]}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                request.method == HttpMethod.Post && request.url.encodedPath == "/v1/auth/logout-others" -> respond(
                    content = """{"ok":true}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                request.method == HttpMethod.Put && request.url.encodedPath == "/v1/profile/merchant" -> {
                    merchantBody = bodyText
                    respond(
                        content = """{"user":{"id":"u-1"},"merchant":{"userId":"u-1","merchantTier":"personal","isRegistered":true}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected request: ${request.method} ${request.url.encodedPath}")
            }
        }

        val api = SolVeltApiClient(baseUrl = "https://solvelt.test", engine = engine)
        try {
            val fetched = api.fetchUserWallets("tok_xyz")
            assertEquals("w-1", fetched.wallets.single().id)

            val added = api.addUserWallet(
                authToken = "tok_xyz",
                req = AddUserWalletRequestDto(
                    cluster = "mainnet-beta",
                    address = "addr2",
                    label = "Vault",
                    setActive = true,
                ),
            )
            assertTrue(addWalletBody.contains("\"cluster\":\"mainnet-beta\""))
            assertTrue(addWalletBody.contains("\"label\":\"Vault\""))
            assertEquals("w-2", added.wallets.single().id)

            val activated = api.setActiveUserWallet("tok_xyz", "w-2")
            assertTrue(activated.wallets.single().isActive)

            val deleted = api.deleteUserWallet("tok_xyz", "w-2")
            assertTrue(deleted.wallets.isEmpty())

            val updatedPrefs = api.updateAccountPreferences(
                authToken = "tok_xyz",
                prefs = AccountPreferencesDto(
                    defaultCurrency = "gbp",
                    defaultSlippageBps = 75,
                    soundboxEnabled = false,
                ),
            )
            assertTrue(prefsBody.contains("\"defaultCurrency\":\"gbp\""))
            assertTrue(prefsBody.contains("\"defaultSlippageBps\":75"))
            assertEquals("gbp", updatedPrefs.preferences.defaultCurrency)
            assertFalse(updatedPrefs.preferences.soundboxEnabled)

            val sessions = api.fetchAccountSessions("tok_xyz")
            assertEquals("Seeker", sessions.sessions.single().deviceLabel)
            assertTrue(sessions.sessions.single().isCurrent)

            val revoked = api.revokeOtherSessions("tok_xyz")
            assertTrue(revoked.ok)

            val merchantRes = api.updateMerchantProfile(
                bearerToken = "tok_xyz",
                request = UpdateMerchantProfileRequestDto(
                    businessName = "Solo Studio",
                    businessCategory = "Freelance / Studio",
                    businessAddress = "",
                    businessEmail = "",
                    businessPhone = "",
                    taxId = "",
                    taxRateBps = 0,
                    taxLabel = "VAT",
                    invoicePrefix = "SS",
                    defaultCurrency = "gbp",
                    receivingWallet = "addr2",
                    receiptFooter = "Thanks!",
                    logoBase64 = "",
                    isRegistered = true,
                    merchantTier = "personal",
                ),
            )
            assertTrue(merchantBody.contains("\"merchantTier\":\"personal\""))
            assertEquals("personal", merchantRes.merchant.merchantTier)
            assertEquals(8, seenMethods.size)
        } finally {
            api.close()
        }
    }
}
