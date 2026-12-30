package com.yopos.app.presentation.common.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.UpiQrGenerator
import java.io.File
import java.io.FileOutputStream

/**
 * Generates a clean, printable branded Self-Order QR card dialog
 * matching the website's Table QR modal (Preview + Download PNG + Share + Copy Link).
 */
@Composable
fun TableQrDialog(
    config: OutletConfig,
    orgId: String,
    outletId: String,
    tableName: String?, // null = General / Counter Self-Order QR
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val label = if (!tableName.isNullOrBlank()) "Table $tableName" else "Counter / General Menu"
    val fileSlug = if (!tableName.isNullOrBlank()) {
        "Table_QR_${tableName.replace(Regex("[^A-Za-z0-9_-]"), "_")}"
    } else {
        "SelfOrder_Menu_QR"
    }

    val url = remember(orgId, outletId, tableName, config) {
        UpiQrGenerator.buildMenuUrl(
            config = config,
            orgId = orgId,
            outletId = outletId,
            tableName = tableName
        )
    }

    val qrBitmap = remember(url) {
        UpiQrGenerator.generateQrBitmap(url, 480)
    }

    val brandedCardBitmap = remember(qrBitmap, config.resName, label, url) {
        qrBitmap?.let { buildBrandedQrCard(it, config.resName.ifBlank { "YO POS" }, label, url) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YoDarkSurface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = YoCrimson)
                Column {
                    Text(
                        text = if (!tableName.isNullOrBlank()) "Self-Order QR" else "Digital Menu QR",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = YoDarkText
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = YoEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (qrBitmap != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White,
                        border = BorderStroke(2.dp, YoCrimson.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = config.resName.ifBlank { "YO POS" },
                                color = Color(0xFF0F172A),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Self-Order QR Code",
                                modifier = Modifier
                                    .size(210.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFFDC143C)
                            ) {
                                Text(
                                    text = if (!tableName.isNullOrBlank()) "SCAN TO ORDER • $tableName" else "SCAN TO VIEW & ORDER",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(YoDarkSurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Could not generate QR", color = YoDarkMuted)
                    }
                }

                Text(
                    text = url,
                    style = MaterialTheme.typography.labelSmall,
                    color = YoDarkMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Download PNG + Share buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (brandedCardBitmap != null) {
                                saveQrPngToGallery(context, brandedCardBitmap, fileSlug)
                            }
                        },
                        enabled = brandedCardBitmap != null,
                        colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Save PNG", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            if (brandedCardBitmap != null) {
                                shareQrPng(context, brandedCardBitmap, fileSlug, "${config.resName} — $label Self-Order QR")
                            }
                        },
                        enabled = brandedCardBitmap != null,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, YoDarkLine),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Share", maxLines = 1)
                    }
                }

                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Self-Order URL", url))
                        Toast.makeText(context, "Self-order link copied!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Link", color = YoEmerald, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = YoDarkMuted, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

private fun buildBrandedQrCard(
    qr: Bitmap,
    restaurantName: String,
    tableLabel: String,
    url: String
): Bitmap {
    val w = 720
    val h = 920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(220, 20, 60)
        style = Paint.Style.STROKE
        strokeWidth = 10f
    }
    canvas.drawRoundRect(RectF(24f, 24f, w - 24f, h - 24f), 36f, 36f, borderPaint)

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(15, 23, 42)
        textSize = 44f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(16, 185, 129)
        textSize = 30f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(220, 20, 60)
    }
    val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 26f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(100, 116, 139)
        textSize = 20f
        textAlign = Paint.Align.CENTER
    }

    canvas.drawText(restaurantName.take(24), w / 2f, 108f, titlePaint)
    canvas.drawText(tableLabel.uppercase(), w / 2f, 158f, subPaint)

    val qrRect = RectF(100f, 195f, 620f, 715f)
    canvas.drawBitmap(qr, null, qrRect, null)

    canvas.drawRoundRect(RectF(120f, 748f, w - 120f, 818f), 35f, 35f, pillPaint)
    canvas.drawText("SCAN TO ORDER INSTANTLY", w / 2f, 793f, pillTextPaint)

    canvas.drawText("Powered by YO POS • ${url.substringAfter("://").substringBefore("/")}", w / 2f, 868f, footPaint)
    return bmp
}

private fun saveQrPngToGallery(context: Context, bmp: Bitmap, fileSlug: String) {
    val fileName = "${fileSlug}_${System.currentTimeMillis().toString().takeLast(4)}.png"
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/YO POS")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create MediaStore entry")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            Toast.makeText(context, "Saved to Gallery: Pictures/YO POS/$fileName", Toast.LENGTH_LONG).show()
        } else {
            val dir = File(context.cacheDir, "qr_codes").apply { mkdirs() }
            val file = File(dir, fileName)
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Toast.makeText(context, "Saved QR PNG — tap Share to export", Toast.LENGTH_SHORT).show()
        }
    }.onFailure {
        Toast.makeText(context, "Failed to save QR: ${it.message}", Toast.LENGTH_SHORT).show()
    }
}

private fun shareQrPng(context: Context, bmp: Bitmap, fileSlug: String, subject: String) {
    runCatching {
        val dir = File(context.cacheDir, "qr_codes").apply { mkdirs() }
        val file = File(dir, "$fileSlug.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Self-Order QR"))
    }.onFailure {
        Toast.makeText(context, "Unable to share QR: ${it.message}", Toast.LENGTH_SHORT).show()
    }
}
