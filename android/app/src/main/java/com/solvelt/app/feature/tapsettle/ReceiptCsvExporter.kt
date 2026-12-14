package com.solvelt.app.feature.tapsettle

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Generates RFC-4180 compliant accounting CSV ledgers for verified TapSettle receipts
 * and shares them securely via FileProvider (using existing cacheDir/receipts path).
 */
object ReceiptCsvExporter {
    private val HEADER = listOf(
        "Invoice",
        "Verified At UTC",
        "Cluster",
        "Merchant",
        "Merchant Pubkey",
        "Item",
        "Subtotal",
        "Tax Label",
        "Tax Rate %",
        "Tax Amount",
        "Tip %",
        "Split",
        "Fiat Total",
        "Received Display",
        "Received Atomic",
        "Settlement Symbol",
        "Confirmed Slot",
        "Tx Signature",
        "Explorer URL",
    ).joinToString(",")

    fun escapeCsvCell(raw: String): String {
        val normalized = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        val needsQuotes = normalized.contains(',') ||
            normalized.contains('"') ||
            normalized.startsWith(' ') ||
            normalized.endsWith(' ')
        if (!needsQuotes) return normalized
        return "\"${normalized.replace("\"", "\"\"")}\""
    }

    fun formatTaxRatePercent(taxRateBps: Int): String {
        if (taxRateBps <= 0) return "0%"
        return if (taxRateBps % 100 == 0) {
            "${taxRateBps / 100}%"
        } else {
            String.format(Locale.US, "%.2f", taxRateBps / 100.0).trimEnd('0').trimEnd('.') + "%"
        }
    }

    fun buildCsv(records: List<VerifiedReceiptRecord>): String {
        val utcFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder(HEADER.length + records.size * 180)
        sb.append(HEADER).append('\n')
        records.forEach { rec ->
            val merchantName = rec.merchantProfile?.businessName?.takeIf { it.isNotBlank() }
                ?: rec.merchantLabel
            val cols = listOf(
                rec.invoiceId,
                utcFormat.format(Date(rec.verifiedAtEpochMs)),
                rec.cluster,
                merchantName,
                rec.merchantPubkey,
                rec.itemNote,
                rec.subtotalFiatDisplay,
                rec.taxLabel,
                formatTaxRatePercent(rec.taxRateBps),
                rec.taxFiatDisplay,
                rec.tipPercent.toString(),
                rec.splitCount.toString(),
                rec.fiatDisplay,
                rec.receivedDisplay,
                rec.receivedAtomic,
                rec.settlementSymbol,
                rec.slot?.toString().orEmpty(),
                rec.signature,
                rec.explorerUrl,
            )
            sb.append(cols.joinToString(",") { escapeCsvCell(it) }).append('\n')
        }
        return sb.toString()
    }

    suspend fun exportAndShareCsv(
        context: Context,
        records: List<VerifiedReceiptRecord>,
    ): Result<Unit> = runCatching {
        require(records.isNotEmpty()) { "No verified receipts available to export." }
        val csvContent = buildCsv(records)
        val outFile = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val file = File(dir, "solvelt-shift-ledger-$stamp.csv")
            file.writeText(csvContent, Charsets.UTF_8)
            file
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "SolVelt Verified Shift Ledger (${records.size} receipts)")
            putExtra(Intent.EXTRA_TEXT, "Verified on-chain TapSettle ledger (${records.size} settlements).")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Export verified ledger CSV"))
    }
}
