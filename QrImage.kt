package com.attendify.pro.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.print.PrintHelper
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

object QrImage {
    fun render(text: String, size: Int): Bitmap {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
        val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    /** Printable ID: QR + name + grade/section. The LRN is intentionally not printed or encoded. */
    fun renderCard(qrText: String, name: String, detail: String): Bitmap {
        val size = 600
        val bmp = Bitmap.createBitmap(size, size + 140, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(Color.WHITE)
        cv.drawBitmap(render(qrText, size), 0f, 0f, null)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textAlign = Paint.Align.CENTER; textSize = 40f; isFakeBoldText = true }
        cv.drawText(name, size / 2f, size + 55f, paint)
        paint.textSize = 30f; paint.isFakeBoldText = false
        cv.drawText(detail, size / 2f, size + 105f, paint)
        return bmp
    }

    fun print(ctx: Context, bmp: Bitmap, jobName: String) {
        PrintHelper(ctx).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }.printBitmap(jobName, bmp)
    }
}
