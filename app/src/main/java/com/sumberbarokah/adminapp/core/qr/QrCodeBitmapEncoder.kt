package com.sumberbarokah.adminapp.core.qr

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Generator bitmap QR offline untuk wire `POSQR-RES|v1|...`.
 * Menghasilkan bitmap kontras tinggi (modul hitam di atas latar putih dengan quiet zone standar).
 */
object QrCodeBitmapEncoder {

    fun encodeToBitmap(
        content: String,
        sizePx: Int = 640,
    ): Bitmap {
        require(content.isNotBlank()) { "Konten QR tidak boleh kosong." }
        require(sizePx >= 128) { "Ukuran bitmap QR terlalu kecil." }

        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "ISO-8859-1",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
        )
        val matrix = QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            hints,
        )
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}
