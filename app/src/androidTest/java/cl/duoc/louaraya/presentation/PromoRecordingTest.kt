package cl.duoc.louaraya.presentation

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import cl.duoc.louaraya.LouArayaApplication
import cl.duoc.louaraya.MainActivity
import cl.duoc.louaraya.domain.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import java.io.File

class PromoRecordingTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    @get:Rule(order = 0) val permission = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
            base.evaluate()
        }
    } }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private val cases get() = (compose.activity.application as LouArayaApplication).container.localUseCases
    private val folder get() = File(context.getExternalFilesDir(null), "promo-video").apply { mkdirs() }
    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
    private fun hold(ms: Long = 2000) { compose.waitForIdle(); SystemClock.sleep(ms) }
    private fun waitText(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun click(text: String) {
        val matcher = hasText(text) and hasClickAction() and isEnabled()
        compose.waitUntil(20_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        val node = compose.onNode(matcher)
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick(); hold(650)
    }
    private fun fill(label: String, text: String) {
        val node = compose.onNodeWithText(label).performScrollTo()
        node.performClick(); node.performTextClearance(); node.performTextInput(text)
        node.assertTextContains(text)
        Espresso.closeSoftKeyboard(); hold(500)
        compose.onNodeWithText(label).assertTextContains(text)
    }
    private fun ready(client: Boolean) = compose.waitUntil(20_000) {
        compose.onAllNodesWithTag(if (client) "tab-catalog" else "tab-products").fetchSemanticsNodes().isNotEmpty()
    }
    private fun home() {
        repeat(6) {
            if (compose.onAllNodesWithTag("tab-home").fetchSemanticsNodes().isEmpty()) Espresso.pressBack()
        }
        compose.onNodeWithTag("tab-home").performClick(); hold(800)
    }
    private fun scene(name: String, block: () -> Unit) {
        shell("rm -f ${folder.absolutePath}/$name.mp4")
        val script = File(folder, "record.sh")
        script.writeText("#!/system/bin/sh\nscreenrecord --size 720x1600 --bit-rate 5000000 --time-limit 60 ${folder.absolutePath}/$name.mp4 >/dev/null 2>&1 </dev/null &\necho \$!\n")
        val pid = shell("sh ${script.absolutePath}").trim()
        require(pid.matches(Regex("[0-9]+"))) { "PID de grabación no válido: $pid" }
        SystemClock.sleep(900)
        try { block(); hold(2500) }
        finally { shell("kill -2 $pid"); SystemClock.sleep(1400) }
        check(File(folder, "$name.mp4").length() > 20000) { "No se grabó $name" }
    }

    @Test fun recordCommercialWalkthrough() {
        runBlocking { cases.initialize(); cases.signOut() }
        compose.activityRule.scenario.recreate(); waitText("Comenzar")
        scene("01-bienvenida") { hold(6500) }

        runBlocking { cases.signIn("cliente.demo", "LouDemo2026!") }
        compose.activityRule.scenario.recreate(); ready(true)
        scene("02-catalogo") {
            hold(2500)
            compose.onNodeWithTag("tab-catalog").performClick(); waitText("Encuentra tu pieza."); hold(3500)
        }
        click("Tapiz Aurora")
        scene("03-detalle-favoritos") {
            hold(2000)
            compose.onNodeWithContentDescription("Guardar favorito").performClick(); hold(1300)
            compose.onNodeWithText("Material").performScrollTo(); hold(3000)
        }
        click("Solicitar esta pieza")
        scene("04-solicitud-cantidad") {
            fill("Cantidad", "3")
            compose.onNodeWithText("Total de referencia").performScrollTo(); hold(2500)
            click("Solicitar compra"); waitText("Solicitud registrada."); hold(2200)
            click("Ver solicitud"); hold(2200)
        }
        val purchase = runBlocking { cases.snapshot().requests.maxBy { it.id } }
        recordRemaining(purchase.id)
    }

    @Test fun recordRemainingScenes() {
        val purchase = runBlocking {
            cases.initialize(); cases.signIn("cliente.demo", "LouDemo2026!")
            cases.snapshot().requests.firstOrNull { it.intention == RequestIntention.PURCHASE && it.status == RequestStatus.PENDING }
                ?: cases.createRequest(1, RequestIntention.PURCHASE, 45000, "Tres piezas para mi espacio", null, quantity = 3)
        }
        compose.activityRule.scenario.recreate(); ready(true)
        recordRemaining(purchase.id)
    }

    private fun recordRemaining(purchaseId: Long) {
        home(); compose.onNodeWithTag("tab-catalog").performClick(); click("Tapiz Aurora"); click("Solicitar esta pieza"); click("Cotización")
        compose.onNodeWithText("Colores").performScrollTo().performTextInput("Crudo y terracota")
        hold(1000)
        compose.onNodeWithText("Colores").assertTextContains("Crudo y terracota")
        Espresso.closeSoftKeyboard(); hold(1000)
        scene("05-personalizada") {
            compose.onNodeWithText("Ancho · cm").performScrollTo(); hold(2500)
            click("Continuar con mi idea"); waitText("Ahora, tu historia.")
            fill("Tipo de evento", "Matrimonio")
            fill("Fecha deseada · AAAA-MM-DD", "2026-12-05")
            click("Registrar solicitud"); waitText("Solicitud registrada."); hold(2000)
        }

        click("Ver solicitud")
        scene("12-cancelacion") {
            click("Cancelar solicitud"); hold(2200); click("Sí, cancelar"); hold(2000)
        }
        runBlocking {
            cases.signIn("admin.demo", "LouDemo2026!")
            val current = cases.snapshot().products.first { it.id == 1L }.stock
            if (current < 5) cases.changeStock(1, 5 - current, StockMovementType.ENTRY, "Existencias para el recorrido comercial")
            if (current > 5) cases.changeStock(1, current - 5, StockMovementType.WITHDRAWAL, "Ajuste del recorrido comercial")
        }
        compose.activityRule.scenario.recreate(); ready(false)
        scene("06-taller-colecciones") {
            hold(2200)
            compose.onNodeWithTag("tab-products").performClick(); hold(2500)
            compose.onNodeWithTag("tab-campaigns").performClick(); hold(3000)
        }
        compose.onNodeWithTag("tab-requests").performClick(); click("Solicitud #${purchaseId} · Compra")
        scene("07-gestion-entrega") {
            compose.onNodeWithText("Cantidad solicitada").performScrollTo(); hold(2000)
            click("Confirmado"); hold(1300)
            fill("Importe acordado · CLP", "135000"); click("Guardar importe acordado"); hold(1000)
            click("Entregado"); hold(1700)
            compose.onNodeWithText("Bodega de esta pieza").performScrollTo(); hold(3000)
        }
        check(runBlocking { cases.snapshot().products.first { it.id == 1L }.stock } == 2)

        recordClient(purchaseId)
    }

    @Test fun recordClientScenes() {
        runBlocking {
            cases.initialize(); cases.signIn("admin.demo", "LouDemo2026!")
            val collectionId = cases.snapshot().collections.firstOrNull { it.name == "Texturas de hogar" }?.id
                ?: cases.saveCollection(cl.duoc.louaraya.domain.model.Collection(name = "Texturas de hogar", description = "Piezas tejidas para dar calidez a tu espacio.", productIds = listOf(1, 2, 3)))
            if (cases.snapshot().campaigns.none { it.name == "Una pieza para tu espacio" })
                cases.saveCampaign(Campaign(name = "Una pieza para tu espacio", collectionId = collectionId, startsOn = "2026-11-01", endsOn = "2026-12-31", published = true))
        }
        compose.activityRule.scenario.recreate(); hold(1500); home(); ready(false)
        scene("06-taller-colecciones") {
            hold(1200); compose.onNodeWithTag("tab-products").performClick(); hold(2200)
            compose.onNodeWithTag("tab-campaigns").performClick(); hold(2200)
        }
        val purchase = runBlocking {
            cases.initialize(); cases.signIn("cliente.demo", "LouDemo2026!")
            cases.snapshot().requests.filter { it.intention == RequestIntention.PURCHASE && it.status == RequestStatus.DELIVERED }.maxBy { it.id }
        }
        recordClient(purchase.id)
    }

    private fun recordClient(purchaseId: Long) {
        runBlocking { cases.signIn("cliente.demo", "LouDemo2026!") }
        compose.activityRule.scenario.recreate(); hold(1500); home(); ready(true)
        scene("08-avisos-seguimiento") {
            compose.onNode(hasContentDescription("Avisos", substring = true)).performClick(); hold(2200)
            compose.onAllNodes(hasText("Solicitud #${purchaseId} actualizada", substring = true) and hasClickAction()).onFirst().performClick(); hold(1200)
            compose.onNodeWithTag("request-status-badge").performScrollTo(); hold(2500)
            compose.onNodeWithText("Total acordado").performScrollTo(); hold(1800)
        }
        home(); click("Escanear QR"); waitText("Leer QR desde imagen")
        val qrFile = File(context.filesDir, "camera-captures/promo-qr.png").apply { parentFile!!.mkdirs() }
        instrumentation.context.assets.open("qr-tapiz-aurora.png").use { source -> qrFile.outputStream().use { source.copyTo(it) } }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", qrFile)
        val result = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        val monitor = instrumentation.addMonitor(IntentFilter(MediaStore.ACTION_PICK_IMAGES).apply { addDataType("image/*") }, result, true)
        try {
            scene("09-qr") {
                hold(2000); click("Leer QR desde imagen"); waitText("La pieza"); hold(3000)
            }
        } finally { instrumentation.removeMonitor(monitor) }
        home(); click("Ver ferias")
        scene("10-ferias") {
            hold(4000)
            compose.onNodeWithText("Ferias y showrooms").performScrollTo(); hold(3000)
        }
        home()
        scene("11-cierre") { hold(4500) }
    }
}
