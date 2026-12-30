package com.sumberbarokah.adminapp

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.components.ComponentRegistrar
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pengujian integrasi inisialisasi ML Kit Barcode Scanning (bundled/offline).
 * Memverifikasi manifest merger (`MlKitInitProvider` & `MlKitComponentDiscoveryService`),
 * instansiasi reflektif setiap `ComponentRegistrar`, pemanggilan nyata
 * `BarcodeScanning.getClient(scannerOptions)`, serta reproduksi akar `NullPointerException`
 * ketika registrar tidak terdaftar (seperti akibat R8 menghapus `<init>()`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MlKitBarcodeInitializationIntegrationTest {

    private var previousMlKitContext: MlKitContext? = null

    @Before
    fun saveMlKitContext() {
        previousMlKitContext = getMlKitContextField()
        setMlKitContextField(null)
    }

    @After
    fun restoreMlKitContext() {
        setMlKitContextField(previousMlKitContext)
    }

    @Test
    fun mergedManifest_declaresMlKitInitProviderAndAllRequiredRegistrars() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pm = app.packageManager

        val providerInfo = pm.resolveContentProvider(
            "${app.packageName}.mlkitinitprovider",
            0,
        )
        assertNotNull("MlKitInitProvider harus terdaftar pada merged manifest", providerInfo)
        assertEquals(
            "com.google.mlkit.common.internal.MlKitInitProvider",
            providerInfo?.name,
        )
        assertFalse("MlKitInitProvider tidak boleh exported", providerInfo?.exported ?: true)

        val discoveryService = pm.getServiceInfo(
            ComponentName(app, "com.google.mlkit.common.internal.MlKitComponentDiscoveryService"),
            PackageManager.GET_META_DATA,
        )
        val metaData = discoveryService.metaData
        assertNotNull("Metadata registrar pada MlKitComponentDiscoveryService wajib ada", metaData)

        val expectedRegistrars = listOf(
            "com.google.mlkit.vision.barcode.internal.BarcodeRegistrar",
            "com.google.mlkit.vision.common.internal.VisionCommonRegistrar",
            "com.google.mlkit.common.internal.CommonComponentRegistrar",
        )
        for (registrarName in expectedRegistrars) {
            val key = "com.google.firebase.components:$registrarName"
            assertEquals(
                "com.google.firebase.components.ComponentRegistrar",
                metaData.getString(key),
            )

            // Simulasi persis cara ComponentDiscovery.instantiate() memuat registrar via refleksi.
            val clazz = Class.forName(registrarName)
            assertTrue(
                "$registrarName harus mengimplementasikan ComponentRegistrar",
                ComponentRegistrar::class.java.isAssignableFrom(clazz),
            )
            val constructor = clazz.getDeclaredConstructor()
            val instance = constructor.newInstance() as ComponentRegistrar
            assertTrue(
                "$registrarName.getComponents() tidak boleh kosong",
                instance.components.isNotEmpty(),
            )
        }
    }

    @Test
    fun barcodeScanningGetClient_succeedsWithRealMlKitContextAndReturnsUsableClient() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Pastikan inisialisasi ML Kit memakai context aplikasi nyata (idempoten).
        val mlKitContext = MlKitContext.initializeIfNeeded(app)
        assertNotNull("MlKitContext tidak boleh null", mlKitContext)

        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()

        val client = BarcodeScanning.getClient(options)
        assertNotNull("BarcodeScanning.getClient(options) harus mengembalikan client valid", client)

        // Pastikan client dapat ditutup dengan bersih tanpa exception.
        client.close()
    }

    @Test
    fun barcodeScanningGetClient_throwsNullPointerExceptionWhenRegistrarsAreMissing() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()

        // Reproduksi tepat kondisi build release saat R8 menghapus <init>() dari ComponentRegistrar:
        // MlKitContext terinisialisasi, tetapi ComponentRuntime tidak memiliki BarcodeRegistrar (zzg).
        MlKitContext.initialize(app, emptyList())
        assertNotNull(MlKitContext.getInstance())

        assertThrows(NullPointerException::class.java) {
            BarcodeScanning.getClient(options)
        }
    }

    @Test
    fun bundledModelAssets_existInDebugResources() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val modelFiles = app.assets.list("mlkit_barcode_models").orEmpty().toSet()
        assertTrue(
            "Model QR offline ML Kit harus tersedia di assets/mlkit_barcode_models/",
            modelFiles.isNotEmpty(),
        )
    }

    private fun getMlKitContextField(): MlKitContext? {
        val field = MlKitContext::class.java.getDeclaredField("zzb")
        field.isAccessible = true
        return field.get(null) as? MlKitContext
    }

    private fun setMlKitContextField(value: MlKitContext?) {
        val field = MlKitContext::class.java.getDeclaredField("zzb")
        field.isAccessible = true
        field.set(null, value)
    }
}
