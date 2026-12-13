package com.solvelt.app.core.cluster

/** Base URL of the deployed SolVelt Cloudflare Worker proxy (`proxy/`), with no trailing slash. */
const val PROXY_BASE_URL = "https://solvelt-proxy.oxakalabs.workers.dev"

/**
 * SolVelt Cloudflare Worker RPC route for Mainnet (`?cluster=mainnet` prevents falling back to the
 * Worker's `devnet` default). Paid RPC keys live exclusively in Worker secrets, never in the APK.
 */
const val PROXY_RPC_URL = "$PROXY_BASE_URL/rpc?cluster=mainnet"

/** Strict per-cluster configuration. Never hardcode an RPC URL or USDC mint outside this enum. */
enum class ClusterConfig(
    val label: String,
    val rpcUrl: String,
    val usdcMint: String,
    /** CAIP-2-style chain id passed to Seeker Connect at authorization time. */
    val seekerChain: String,
    /** Value of the `cluster` query parameter on explorer.solana.com, or null for mainnet. */
    val explorerClusterParam: String?,
) {
    DEVNET(
        label = "Devnet Sandbox",
        rpcUrl = "https://api.devnet.solana.com",
        usdcMint = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU",
        seekerChain = "solana:devnet",
        explorerClusterParam = "devnet",
    ),
    MAINNET(
        label = "Mainnet",
        rpcUrl = PROXY_RPC_URL,
        usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        seekerChain = "solana:mainnet",
        explorerClusterParam = null,
    );

    fun explorerTxUrl(signature: String): String =
        "https://explorer.solana.com/tx/$signature" +
            (explorerClusterParam?.let { "?cluster=$it" } ?: "")

    companion object {
        val DEFAULT = DEVNET
    }
}
