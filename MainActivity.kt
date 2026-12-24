package com.redmi.hdranalyzer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics as CC
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.DynamicRangeProfiles as DR
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecProfileLevel as PL
import android.media.MediaCodecList
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val targets = listOf(
        Size(3840, 2160) to 30, Size(1920, 1080) to 60,
        Size(1920, 1080) to 30, Size(1280, 720) to 30
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply { setTextIsSelectable(true); textSize = 12f }
        val share = Button(this).apply {
            this.text = "Bagikan laporan"
            setOnClickListener {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text.text.toString())
                startActivity(Intent.createChooser(send, "Bagikan"))
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(share)
            addView(ScrollView(context).apply { addView(text) })
        })
        reportView = text
        text.text = report()
        if (checkSelfPermission(Manifest.permission.CAMERA) != 0)
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
    }

    private var reportView: TextView? = null

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        reportView?.text = report()
    }

    private fun report() = buildString {
        appendLine("${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        cameras()
        encoders()
        appendLine("\nCatatan: ini kemampuan yang DIDEKLARASIKAN, belum bukti hasil rekaman.")
    }

    private fun StringBuilder.cameras() {
        val cm = getSystemService(CameraManager::class.java)
        val official = cm.cameraIdList.toList()
        // ID 0..15 ikut diperiksa agar kamera tersembunyi terlihat
        val ids = (official + (0..15).map { it.toString() }).distinct()
        for (id in ids) {
            try {
                val c = cm.getCameraCharacteristics(id)
                appendLine("\n=== Kamera $id ${if (id in official) "(resmi)" else "(tersembunyi)"} ===")
                appendLine("Arah: ${if (c.get(CC.LENS_FACING) == CC.LENS_FACING_BACK) "belakang" else "depan/lain"}")
                appendLine("Focal: ${c.get(CC.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.joinToString()} mm")
                appendLine("Zoom: ${c.get(CC.CONTROL_ZOOM_RATIO_RANGE)}")
                appendLine("Physical ID: ${c.physicalCameraIds}")
                appendLine("Hardware level: ${c.get(CC.INFO_SUPPORTED_HARDWARE_LEVEL)}")
                val caps = c.get(CC.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                appendLine("Capabilities: ${caps.joinToString()}")
                val tenBit = CC.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT in caps
                appendLine("Output 10-bit: ${yes(tenBit)}")
                val p = c.get(CC.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)?.supportedProfiles ?: emptySet()
                appendLine("HLG10: ${yes(DR.HLG10 in p)} | HDR10: ${yes(DR.HDR10 in p)} | HDR10+: ${yes(DR.HDR10_PLUS in p)}")
                appendLine("Semua profil (nilai): $p")
                appendLine("EIS: ${c.get(CC.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)?.joinToString()}")
                appendLine("OIS: ${c.get(CC.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.joinToString()}")
                val map = c.get(CC.SCALER_STREAM_CONFIGURATION_MAP)
                val sizes = map?.getOutputSizes(MediaCodec::class.java) ?: emptyArray()
                for ((s, fps) in targets) {
                    val ok = s in sizes && map!!.getOutputMinFrameDuration(MediaCodec::class.java, s)
                        .let { it > 0 && it <= 1_000_000_000L / fps + 1000 }
                    appendLine("  ${s.width}x${s.height}@$fps: ${yes(ok)}")
                }
            } catch (e: Exception) {
                if (id in official) appendLine("Kamera $id gagal dibaca: ${e.message}")
            }
        }
    }

    private fun StringBuilder.encoders() {
        appendLine("\n=== Encoder HEVC ===")
        for (info in MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos) {
            if (!info.isEncoder || "video/hevc" !in info.supportedTypes) continue
            val caps = info.getCapabilitiesForType("video/hevc")
            val p = caps.profileLevels.map { it.profile }.toSet()
            appendLine("\n${info.name} (hardware: ${yes(info.isHardwareAccelerated)})")
            appendLine("Main10: ${yes(PL.HEVCProfileMain10 in p)} | HDR10: ${yes(PL.HEVCProfileMain10HDR10 in p)} | HDR10+: ${yes(PL.HEVCProfileMain10HDR10Plus in p)}")
            appendLine("HDR editing: ${yes(caps.isFeatureSupported("hdr-editing"))}")
            for ((s, fps) in targets) {
                val ok = caps.videoCapabilities?.areSizeAndRateSupported(s.width, s.height, fps.toDouble()) == true
                appendLine("  ${s.width}x${s.height}@$fps: ${yes(ok)}")
            }
        }
    }

    private fun yes(b: Boolean) = if (b) "YA" else "TIDAK"
}
