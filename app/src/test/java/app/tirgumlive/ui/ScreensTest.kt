package app.tirgumlive.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import app.tirgumlive.History
import app.tirgumlive.MacLink
import app.tirgumlive.MicCheck
import app.tirgumlive.R
import app.tirgumlive.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws every screen of 0.12 on the JVM, light, dark and at the phone's largest font: they compose without a
 * crash, and with -Pscreens.out=<dir> each is saved as a PNG (for the contrast check and to look at).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w412dp-h915dp-xxhdpi", application = android.app.Application::class)
class ScreensTest {
    /** Also in a run with -PspeakerCall: what the trial leaves out is looked at here. */
    @org.junit.Before fun allParts() { app.tirgumlive.Parts.micCalls = false }
    @org.junit.After fun partsBack() { app.tirgumlive.Parts.micCalls = app.tirgumlive.BuildConfig.SPEAKER_CALL }


    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val now = System.currentTimeMillis()

    private val call = History.Session("20261128-105200", "call", now - 3_600_000, now - 3_600_000 + 134_000).apply {
        lines += History.Line(1, "other", 16.0, "לוטם דנט, שלום המרפאות והמוקד סגורים כעת", "«Лотем Дент», здравствуйте. Клиники и центр сейчас закрыты.", true)
        lines += History.Line(2, "other", 20.0, "מועדי פעילות המוקד הינם בימים א' עד ה'", "Центр работает с воскресенья по четверг с 8:00 до 20:00.", true)
        lines += History.Line(100_001, "me", 80.0, "שלום, אני רוצה לקבוע תור לרופא שיניים", "Здравствуйте, я хочу записаться к стоматологу.", true)
        presses += History.Press('5', "Получить ссылку на приложение", 58.0)
        meDone = true
    }
    private val mic = History.Session("20261127-114000", "mic", now - 86_400_000L * 2, now - 86_400_000L * 2 + 180_000).apply {
        lines += History.Line(1, "mic", 3.0, "קחו מספר וחכו, יקראו לכם", "Возьмите талон и подождите, вас вызовут.", true)
    }

    private val actions = object : AppActions {
        override fun nameOf(s: History.Session) = if (s.kind == "mic") "Микрофон" else "Лотем Дент"
        override fun knob(name: String) = mapOf("deadline" to "3.0", "pause" to "0.8", "weekdays" to "true", "lang" to "he",
            "other" to "f")[name] ?: "true"
    }

    private fun ready() = AppState().apply {
        micAllowed = true; callAccess = CallAccessUi.READY; overlayAllowed = true
        callLogAllowed = true; notificationsAllowed = true
        history += call; history += mic
        memLine = "работает: —\nприложение 212 МБ, ОЗУ свободно 3.2 из 11.6 ГБ"
        version = "0.12.0-pixel"
    }

    private fun inCall() = ready().apply {
        macMode = true
        session = SessionUi("call", "Лотем Дент", now - 72_000, "звонок, голос собеседника")
        elapsed = 72
        cards += CardUi(1, "לוטם דנט שלום, המרפאות והמוקד סגורים כעת".split(' '), 7, "«Лотем Дент», здравствуйте. Клиники и центр сейчас закрыты.", at = 16.0, final = true)
        cards += CardUi(2, "מועדי פעילות המוקד הינם בימים א' עד ה'".split(' '), 8, "Центр работает с воскресенья по четверг с 8:00 до 20:00.", at = 20.0, final = true, doubt = app.tirgumlive.live.Doubt(setOf(2), true))
        cards += CardUi(3, "לקבלת קישור להורדת אפליקציית לוטם דנט למכשיר".split(' '), 4, "Для получения ссылки на загрузку приложения…", open = true, at = 50.0)
        menu += MenuItemUi('1', "Клиники Рамат-Ган", "למרפאת רמת גן", false)
        menu += MenuItemUi('2', "Клиники Хайфа", "למרפאת חיפה", false)
        menu += MenuItemUi('3', "Самостоятельные действия без необходимости…", "כפעולות עצמאיות ללא צורך בהמתנות נציג", false)
        menu += MenuItemUi('4', "Часы работы", "לשעות הפעילות", false)
        menu += MenuItemUi('5', "Получить ссылку на приложение", "לקבלת קישור", true)
    }

    private fun firstRun() = AppState().apply {
        micAllowed = true; callAccess = CallAccessUi.NOT_PAIRED
    }

    private fun shot(name: String, state: AppState, start: String, dark: Boolean = false, font: Float = 1f, with: AppActions = actions) {
        rule.setContent {
            Frame(dark, font) { TirgumApp(state, with, start) }
        }
        rule.waitForIdle()
        save(name)
    }

    @Composable
    private fun Frame(dark: Boolean, font: Float, content: @Composable () -> Unit) {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalForceDark provides dark, LocalDensity provides Density(d.density, font), content = content)
    }

    private fun save(name: String) {
        val dir = System.getProperty("screens.out") ?: return
        // captureToImage waits for a redraw that never comes under Robolectric here: the window is drawn by hand
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bitmap = drawn(v)
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The window as the phone's graphics chip draws it: a plain bitmap's canvas has no blur. */
    private fun drawn(v: android.view.View): Bitmap {
        val node = android.graphics.RenderNode("window").apply { setPosition(0, 0, v.width, v.height) }
        v.draw(node.beginRecording(v.width, v.height)); node.endRecording()
        return android.media.ImageReader.newInstance(v.width, v.height, android.graphics.PixelFormat.RGBA_8888, 1).use { reader ->
            android.graphics.HardwareRenderer().run {
                setSurface(reader.surface); setContentRoot(node)
                createRenderRequest().setWaitForPresent(true).syncAndDraw()
                val image = reader.acquireNextImage()
                val plane = image.planes[0]
                val wide = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, v.height, Bitmap.Config.ARGB_8888)
                wide.copyPixelsFromBuffer(plane.buffer)
                image.close(); destroy()
                Bitmap.createBitmap(wide, 0, 0, v.width, v.height)
            }
        }
    }

    private fun nearby() = ready().apply {
        phoneReady = true; exactReady = true; exactRam = true; phoneMode = "exact"
        session = SessionUi("mic", "Микрофон", now - 40_000, "микрофон")
        cards += CardUi(1, "קחו מספר וחכו, יקראו לכם".split(' '), 5, "Возьмите талон и подождите, вас вызовут.", side = "mic", final = true)
        cards += CardUi(2, "הרופא יקבל אתכם בעוד רבע שעה".split(' '), 6, "Врач примет вас через пятнадцать минут.", side = "mic", final = true)
        cards += CardUi(3, "תביאו בבקשה את ההפניה".split(' '), 4, "Принесите, пожалуйста, направление", side = "mic")
    }

    /** The phone did not keep up with «Точный»: a card says so among the phrases, on the first page and in a call. */
    @Test fun exactGivenUp() {
        val state = nearby().apply { exactOffered = true }
        state.dropExact(tr(R.string.exact_off))
        rule.setContent { Frame(false, 1f) { TirgumApp(state, actions, "home") } }
        rule.waitForIdle(); save("cards-exact-off")
        rule.onNodeWithText("✓ ⚡ Быстрый").assertExists()
        rule.onNodeWithText("Телефон не успевает за точным режимом", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("✓ готово").assertCountEquals(2)      // the card is no phrase
    }
    @Test fun exactGivenUpInACall() {
        shot("live-exact-off", inCall().apply { dropExact(tr(R.string.exact_off)) }, "live")
        rule.onNodeWithText("Телефон не успевает за точным режимом", substring = true).assertExists()
    }

    /** The first page: mode, status, cards with their words, three buttons. */
    @Test fun cards() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions {
            override fun togglePause() { got += "pause" }
            override fun stopSession() { got += "stop" }
            override fun startMic() { got += "start" }
        }
        val state = nearby()
        rule.setContent { Frame(false, 1f) { TirgumApp(state, acts, "home") } }
        rule.waitForIdle(); save("cards")
        rule.onNodeWithText("Точный", substring = true).assertDoesNotExist()      // put away, though it was chosen and its model is here
        assertTrue(!state.exactOn)
        rule.onAllNodesWithText("⋯ черновик").assertCountEquals(2)      // the phrase waiting for its final text, and the open card
        rule.onAllNodesWithText("✓ готово").assertCountEquals(2)
        rule.onNodeWithText("קחו מספר וחכו, יקראו לכם").assertExists()
        rule.onNodeWithText("Пауза").performClick()
        state.session = state.session!!.copy(paused = true)
        rule.waitForIdle(); save("cards-paused")
        rule.onNodeWithText("‖ Пауза · на телефоне · без интернета").assertExists()
        rule.onNodeWithText("Продолжить").performClick()
        rule.onNodeWithText("Закончить").performClick()
        state.session = null
        rule.waitForIdle()
        rule.onNodeWithText("○ Не слушаю · на телефоне · без интернета").assertExists()
        rule.onNodeWithText("Слушать").performClick()
        assertEquals(listOf("pause", "pause", "stop", "start"), got)
    }
    /** A pause says so everywhere: nothing is recorded, no cards are promised, and no button breaks inside its word. */
    @Test fun pausedWithNothingSaid() = paused("cards-paused-empty")
    @Test @Config(qualifiers = "ru-rRU-w360dp-h740dp-xxhdpi") fun pausedOnANarrowPhone() = paused("cards-paused-narrow")
    private fun paused(name: String) {
        shot(name, ready().apply { session = SessionUi("mic", "Микрофон", now, paused = true); recording = true; phoneReady = true }, "home")
        rule.onNodeWithText("‖ Пауза · на телефоне · без интернета").assertExists()
        rule.onNodeWithText("● запись", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Пауза. Нажми «Продолжить», чтобы слушать дальше.").assertExists()
        for (word in listOf("Продолжить", "Закончить")) {
            val laid = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            rule.onNodeWithText(word, useUnmergedTree = true).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(laid)
            assertEquals(word, 1, laid.single().lineCount)
        }
    }
    /** «Точный» can be brought back: its switch, with its words. */
    @Test fun cardsWithExact() {
        shot("cards-exact", nearby().apply { exactOffered = true }, "home")
        rule.onNodeWithText("✓ 🎯 Точный").assertExists()
        rule.onNodeWithText("экспериментальный").assertExists()
    }
    /** A sign and words, not a color; put away it stays away, and a pause does not ask for it. */
    @Test fun aFarVoiceIsSaid() {
        val hint = "Плохо слышно, поднеси телефон ближе"
        try {
            MacLink.far = true
            val s = nearby()
            shot("cards-far", s, "home")
            rule.onNodeWithText(hint).assertExists()
            s.session = SessionUi("mic", "Микрофон", now, paused = true); rule.waitForIdle()
            rule.onNodeWithText(hint).assertDoesNotExist()
            s.session = SessionUi("mic", "Микрофон", now); rule.waitForIdle()
            rule.onNodeWithContentDescription("Скрыть").performClick(); rule.waitForIdle()
            rule.onNodeWithText(hint).assertDoesNotExist()
        } finally { MacLink.far = false }
    }
    @Test fun cardsDark() = shot("cards-dark", nearby(), "home", dark = true)
    @Test fun cardsXl() = shot("cards-xl", nearby(), "home", font = 2f)
    /** The speakerphone trial during a call: the call's buttons above those of the page. */
    @Test fun cardsCallKeys() = shot("cards-keys", nearby().apply { callKeys = true }, "home", dark = true)
    @Test fun cardsCallKeysXl() = shot("cards-keys-xl", nearby().apply { callKeys = true; micOff = true }, "home", font = 2f)
    /** The trial with «Точный» chosen: the switch above, the call's buttons below. */
    @Test fun cardsCallKeysExact() = shot("cards-keys-exact", nearby().apply { callKeys = true; exactOffered = true; exactReady = true; exactRam = true; phoneMode = "exact" }, "home")
    @Test fun cardsEmpty() { shot("cards-empty", ready().apply { phoneReady = true }, "home"); rule.onNodeWithText("Нажми «Слушать»", substring = true).assertExists() }
    @Test fun cardsWithoutPack() {
        shot("cards-nopack", AppState(), "home")
        rule.onNodeWithText("Открыть пакеты").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("⚡ Стандартный · 69 МБ").assertExists()
    }
    @Test fun aCallOpensFromTheFirstPage() {
        shot("cards-call", inCall(), "home")
        rule.onNodeWithText("Перевожу звонок", substring = true).assertExists()
        rule.onAllNodesWithText("Открыть звонок")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Завершить").assertExists()
    }
    /** 16.12: one row of signs and words (Mac, other side, menu); the last phrase big; two buttons below. */
    @Test fun live() {
        shot("live", inCall(), "live")
        rule.onNodeWithText("Звонок · 01:12").assertExists()
        rule.onNodeWithText("✓ готово · 0:16").assertExists()
        rule.onNodeWithText("? не точно · 0:20").assertExists()          // the phrase says it, and its doubtful word
        rule.onNodeWithText("מועדי פעילות המוקד(?) הינם בימים א' עד ה'").assertExists()
        rule.onNodeWithText("Запись").assertDoesNotExist()
        rule.onNodeWithText("Мак выкл.").assertExists()
        rule.onNodeWithText("Авто").assertExists()
        rule.onNodeWithText("Меню 5").assertExists()
        rule.onNodeWithText("Озвучить").assertExists()
        rule.onNodeWithText("запись и расшифровка").assertDoesNotExist()
        rule.onNodeWithText("Собеседник").assertDoesNotExist()
        rule.onNodeWithText("чистовик").assertDoesNotExist()
        rule.onNodeWithText("Сказать").assertDoesNotExist()
        rule.onNodeWithText("Клавиши").assertExists()
        rule.onNodeWithText("Завершить").assertExists()
        rule.onNodeWithText("Звонилка").assertDoesNotExist()
        rule.onNodeWithText("Пауза перевода").assertDoesNotExist()
        rule.onNodeWithText("Говорю сам").assertDoesNotExist()
        rule.onNodeWithText("Собеседник говорит:").assertDoesNotExist()
        rule.onNodeWithText("⋯ черновик · 0:50").assertExists()
        rule.onNodeWithText("⋯ черновик").assertExists()                 // the open card
        rule.onNodeWithText("перевожу").assertDoesNotExist()
    }
    /** The packs: sizes in words, a phone without the memory, a download, and no Wi-Fi with its two ways out. */
    @Test fun packs() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions {
            override fun downloadPack(pack: app.tirgumlive.Pack, mobile: Boolean) { got += "$pack $mobile" }
            override fun stopDownload() { got += "stop" }
        }
        val state = AppState().apply { exactOffered = true; exactRam = true; freeBytes = 41_300_000_000L }
        rule.setContent { Frame(false, 1f) { TirgumApp(state, acts, "packs") } }
        rule.waitForIdle(); save("packs")
        rule.onNodeWithText("⚡ Стандартный · 69 МБ").assertExists()
        rule.onNodeWithText("🎯 Полный · 3,56 ГБ").assertExists()
        rule.onNodeWithText("⬇ Скачать 69 МБ").performClick()
        state.download = DownloadUi(app.tirgumlive.Pack.STANDARD, 20_000_000, app.tirgumlive.Pack.STANDARD.size)
        rule.waitForIdle(); save("packs-loading")
        rule.onNodeWithText("Скачано 20 МБ из 69 МБ · 28%").assertExists()
        rule.onNodeWithText("Остановить").performClick()
        state.download = state.download!!.copy(problem = app.tirgumlive.PackProblem.NoWifi())
        state.standardLeft = 49_288_134
        rule.waitForIdle(); save("packs-nowifi")
        rule.onNodeWithText("Скачать через мобильный интернет (49 МБ)").performClick()
        rule.onNodeWithText("⬇ Продолжить: осталось 49 МБ").performClick()
        assertEquals(listOf("STANDARD false", "stop", "STANDARD true", "STANDARD false"), got)
        state.exactRam = false
        rule.waitForIdle()
        rule.onNodeWithText("✕ Этому телефону не хватит памяти для «Точного»").assertExists()
    }
    /** While «Точный» is put away: one pack, and the big model of before can be deleted. */
    @Test fun packsWithoutExact() {
        shot("packs-one", AppState().apply { phoneReady = true; exactReady = true; exactRam = true; freeBytes = 41_300_000_000L }, "packs")
        rule.onNodeWithText("⚡ Стандартный · 69 МБ").assertExists()
        rule.onNodeWithText("Полный", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Удалить «Точный»", substring = true).assertExists()
    }
    /** 0.56.0: the check of each microphone; the back one can be chosen where Android lists it. */
    @Test fun mics() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions { override fun setPref(name: String, value: String) { got += "$name=$value" } }
        val state = ready()
        val mic = MicCheck.Mic(3, MicCheck.Place.BACK, "№ 3 · адрес «back»")
        rule.setContent { Frame(false, 1f) { TirgumApp(state, acts, "mics") } }
        rule.waitForIdle()
        rule.onNodeWithText("Задний микрофон").assertDoesNotExist()
        rule.onNodeWithText("Слушать собеседника").performScrollTo().performClick()
        assertEquals(listOf("listen=away"), got)
        state.backMic = true
        MicCheck.mics += mic
        MicCheck.takes += MicCheck.Take(mic, MicCheck.Mode.RAW, "UNPROCESSED",
            false, "нижний, у зарядки", MicCheck.Level(-30.0, -52.0), File("x"), seconds = 12.4)
        rule.waitForIdle()
        rule.onNodeWithText("Задний микрофон").assertExists()
        rule.onNodeWithText("⚠ Android не дал выбрать этот микрофон. Писал: нижний, у зарядки").assertExists()
        rule.onNodeWithText("Длина 0:12 · речь над фоном 22 дБ").assertExists()
        rule.onAllNodesWithText("⏺ Записать").assertCountEquals(2)          // a line for each mode, one of them recorded
        rule.onAllNodesWithText("▶ Прослушать").assertCountEquals(1)
        save("mics")
        MicCheck.mics.clear(); MicCheck.takes.clear()
    }
    /** 0.56.1: a recording is found again by its log line; deleting asks first and takes the files and the log. */
    @Test fun micRecordings() {
        val check = MicCheck
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(app.getExternalFilesDir(null), "mic_check").apply { mkdirs() }
        val mic = MicCheck.Mic(3, MicCheck.Place.BACK, "№ 3")
        val f = File(dir, "a.wav").apply { writeBytes(MicCheck.header(0)) }
        val t = MicCheck.Take(mic, MicCheck.Mode.USUAL, "VOICE_RECOGNITION", true, "канал 3 из 3",
            MicCheck.Level(-30.5, -52.0), f, seconds = 7.5)
        val line = check.write(t, java.util.Date(), "back", "bottom 0:1")
        assertEquals(t, check.read(line, dir))
        assertEquals(null, check.read(check.write(t.copy(file = File(dir, "gone.wav")), java.util.Date(), "back", "bottom 0:1"), dir))
        assertEquals(null, check.read(check.write(t.copy(level = null), java.util.Date(), "back", "bottom 0:1"), dir)!!.level)
        assertEquals(null, check.read(line.replace("\"routed\"", "\"old\"").replace("\"chosen\":true", "\"chosen\":false"), dir))
        val all = MicCheck.All(listOf(MicCheck.Channel(1, MicCheck.Level(-30.0, -45.0), f),
            MicCheck.Channel(2, MicCheck.Level(-30.0, -50.0), f),
            MicCheck.Channel(3, null, null, "пусто или копия другого канала")), 9.0)
        val allLine = check.writeAll(all, java.util.Date(), f, "routed" to "bottom")
        assertEquals(all, check.readAll(allLine, dir)); assertEquals(null, check.readAll(line, dir)); assertEquals(null, check.read(allLine, dir))
        File(dir, "log.jsonl").writeText(line + "\n" + allLine + "\n")
        rule.setContent { Frame(false, 1f) { TirgumApp(ready(), actions, "mics") } }
        rule.waitForIdle()
        assertEquals(listOf(t), check.takes.toList()); assertEquals(all, check.all)
        check.mics += mic; rule.waitForIdle()
        rule.onNodeWithText("Канал 2: 20 дБ ★ больше всех").assertExists()
        save("mics-all")
        check.mics.clear()
        rule.onNodeWithText("Удалить записи (1)").performScrollTo().performClick()
        rule.onNodeWithText("Оставить").performClick()
        assertEquals(true, f.exists())
        rule.onNodeWithText("Удалить записи (1)").performScrollTo().performClick()
        rule.onNodeWithText("Удалить").performClick()
        rule.waitForIdle()
        assertEquals(false, dir.exists()); assertEquals(0, check.takes.size)
    }
    /** 16.12: scrolling up by hand stops following the last phrase; «К последней фразе» brings it back and follows again. */
    @Test fun liveScrollByHand() {
        val state = inCall().apply {
            cards.clear(); menu.clear()
            for (i in 1..30) cards += CardUi(i, "שלום עולם $i".split(' '), 2, "Фраза номер $i.", at = i * 3.0, final = true)
        }
        shot("live-scroll", state, "live")
        rule.onNodeWithText("Фраза номер 30.").assertExists()
        rule.onNodeWithText("К последней фразе").assertDoesNotExist()
        rule.onNode(hasScrollAction()).performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onNodeWithText("К последней фразе").assertExists()
        rule.onNodeWithText("Фраза номер 30.").assertDoesNotExist()
        state.cards += CardUi(31, "שלום עולם 31".split(' '), 2, "Фраза номер 31.", at = 93.0, final = true)
        rule.waitForIdle()
        rule.onNodeWithText("Фраза номер 31.").assertDoesNotExist()      // a new phrase does not pull the text down
        save("live-scroll-up")
        rule.onNodeWithText("К последней фразе").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Фраза номер 31.").assertExists()
        rule.onNodeWithText("К последней фразе").assertDoesNotExist()
        rule.onNode(hasScrollAction()).performTouchInput { swipeDown() }
        rule.onNode(hasScrollAction()).performTouchInput { swipeUp(); swipeUp(); swipeUp() }
        rule.waitForIdle()
        rule.onNodeWithText("К последней фразе").assertDoesNotExist()   // back at the end by hand: following again
    }
    /**
     * The other side's gender for the Mac, a sign and a word: a call starts on auto, the sign shows whom the Mac
     * hears, a tap goes to the actions.
     */
    @Test fun otherGender() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions { override fun setOtherGender(gender: String) { got += gender } }
        MacLink.heardGender = ""
        rule.setContent { Frame(false, 1f) { TirgumApp(inCall(), acts, "live") } }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Собеседник: авто. Изменить").assertExists()
        MacLink.heardGender = "m"
        rule.waitForIdle()
        save("live-gender")
        rule.onNodeWithText("Авто: муж.").assertExists()
        rule.onNodeWithContentDescription("Собеседник: авто, слышу мужчину. Изменить").performClick()
        rule.waitForIdle()
        save("live-gender-menu")
        rule.onNodeWithContentDescription("Собеседник: определять по речи, выбрано").assertExists()
        rule.onNodeWithContentDescription("Собеседник: женщина").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Собеседник: авто, слышу мужчину. Изменить").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Собеседник: мужчина").performClick()
        assertEquals(listOf("f", "m"), got)
        MacLink.heardGender = ""
    }
    /** 16.12: «Без звука» in the call's row turns the Russian voice on. */
    @Test fun voiceChip() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions { override fun setPref(name: String, value: String) { got += "$name=$value" } }
        rule.setContent { Frame(false, 1f) { TirgumApp(inCall(), acts, "live") } }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Озвучка перевода выключена. Включить").performClick()
        assertEquals(listOf("speak_ru=true"), got)
    }
    @Test fun macScreen() {
        shot("mac", ready(), "mac")
        rule.onNodeWithText("Мужчина").assertExists()
        rule.onNodeWithText("Авто").assertExists()
    }
    /** The microphone is on by default, with a ✓; a tap turns it off: struck out, no ✓. */
    @Test fun micToggles() {
        val got = mutableListOf<String>()
        val st = inCall()
        val acts = object : AppActions by actions { override fun micToggle() { got += "mic"; st.micOff = !st.micOff } }
        rule.setContent { Frame(false, 1f) { TirgumApp(st, acts, "live") } }
        rule.waitForIdle()
        rule.onNodeWithText("✓").assertExists()
        rule.onNodeWithContentDescription("Микрофон включён").assertExists().performClick()
        rule.waitForIdle()
        assertEquals(listOf("mic"), got)
        rule.onNodeWithText("✓").assertDoesNotExist()
        rule.onNodeWithContentDescription("Микрофон выключен").assertExists()
        save("live-mic-off")
    }
    /** With «Показывать иврит» off a tap shows a phrase's Hebrew. */
    @Test fun hebrewOnATap() {
        shot("live-no-hebrew", inCall().apply { showHebrew = false }, "live")
        val he = "לוטם דנט שלום, המרפאות והמוקד סגורים כעת"
        rule.onNodeWithText(he).assertDoesNotExist()
        rule.onNodeWithText("«Лотем Дент», здравствуйте", substring = true).performClick()
        rule.onNodeWithText(he).assertExists()
    }
    /** «Громкая»: the button follows the phone's word, not the tap. */
    @Test fun loudspeaker() {
        var taps = 0
        val st = inCall()
        val acts = object : AppActions by actions { override fun speakerToggle() { taps++ } }
        rule.setContent { Frame(false, 1f) { TirgumApp(st, acts, "live") } }
        rule.waitForIdle()
        rule.onNodeWithText("Громкая").assertExists()
        rule.onNodeWithContentDescription("Громкая связь выключена").performClick()
        rule.waitForIdle()
        assertEquals(1, taps)
        rule.onNodeWithContentDescription("Громкая связь выключена").assertExists()
        st.speakerOn = true
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Громкая связь включена").assertExists()
        save("live-speaker")
    }
    /** 17.12: a call with nothing heard ends on one «Готово»; no «Сохранить · Отправить» (a call with words opens its transcript). */
    @Test fun afterCall() {
        val st = inCall().apply { session = null; lastCall = call.id; lastTitle = "Лотем Дент" }
        rule.setContent { Frame(false, 1f) { TirgumApp(st, actions, "live") } }
        rule.waitForIdle()
        save("live-after")
        rule.onNodeWithText("Сохранить").assertDoesNotExist()
        rule.onNodeWithText("Отправить").assertDoesNotExist()
        rule.onNodeWithText("Готово").assertExists()
        rule.onNodeWithText("Сказать").assertDoesNotExist()
    }

    /** 17.12: a call's transcript at its end takes the live screen's place. */
    @Test fun transcriptAtEnd() {
        val st = inCall().apply { session = null; history += call; route = "call:${call.id}" }
        rule.setContent { Frame(false, 1f) { TirgumApp(st, actions, "live") } }
        rule.waitForIdle()
        save("call-at-end")
        rule.onNodeWithText("Готово").assertDoesNotExist()
        rule.onNodeWithContentDescription("Поделиться текстом").assertExists()
    }

    /** 17.12: the app's own keypad sends the tone, no jump to the dialer. */
    @Test fun keypad() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions {
            override fun press(digit: Char, fromApp: Boolean, typed: Boolean) { got += "press $digit" + if (typed) " typed" else "" }
            override fun hangUp() { got += "hang up" }
            override fun toDialer() { got += "dialer" }
        }
        rule.setContent { Frame(false, 1f) { TirgumApp(inCall(), acts, "live") } }
        rule.onNodeWithText("Клавиши").performClick()
        rule.waitForIdle()
        save("live-keypad")
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithText("#").performClick()
        rule.onNodeWithText("Завершить").performClick()
        rule.waitForIdle()
        assertEquals(listOf("press 5 typed", "press # typed", "hang up"), got)
    }
    @Test fun liveDark() = shot("live-dark", inCall(), "live", dark = true)
    @Test fun liveXl() = shot("live-xl", inCall(), "live", font = 2f)
    /** 0.13: a menu with Russian and English in it, and a card in Russian. */
    private fun languages() = ready().apply {
        session = SessionUi("call", "Лотем", System.currentTimeMillis() - 95_000, input = "звонок, голос собеседника")
        cards += CardUi(1, "וברוכים הבאים למוקד לוטם ללא הפסקה.".split(' '), 6, "Добро пожаловать в центр «Лотем» без перерыва.", at = 0.7, final = true)
        cards += CardUi(2, "ללכד מאה בלורת אל-ערבייה".split(' '), 4, "Для обслуживания на русском языке, пожалуйста, нажмите три.", at = 6.2,
            final = true, lang = "ru", speech = listOf(SpeechUi("ru", "Для обслуживания на русском языке, пожалуйста, нажмите три.", null)))
        cards += CardUi(3, "פור סרוויס באנגלית פרספור".split(' '), 4, "Для обслуживания на английском нажмите 4.", at = 13.4,
            final = true, lang = "en", speech = listOf(SpeechUi("en", "For service in English, press four.", "Для обслуживания на английском нажмите 4.")))
        cards += CardUi(4, "המערכת ממתינה לבחירתכם, בשירות בשפה העברית, אנא הקישו אחת".split(' '), 9, "Система ждёт вашего выбора. Для обслуживания на иврите нажмите 1.",
            at = 24.1, final = true, speech = listOf(SpeechUi("ru", "Пожалуйста, нажмите три.", null)))
    }
    @Test fun liveLanguages() { shot("live-languages", languages(), "live"); rule.onNodeWithText("ЛОТЕМ · 0:13 · ПО-АНГЛИЙСКИ").assertExists() }
    /** 0.38.0: the phone has no models of its own: «Для отладки» has the memory, not the space and packs of models. */
    @Test fun debugHasMemoryNoModels() {
        shot("debug-memory", languages().apply { session = null }, "debug")
        rule.onNodeWithText("Память").performScrollTo().assertExists()
        for (t in listOf("Место", "Распознавание английского и русского", "Распознавание собеседника по-английски", "Черновой перевод"))
            rule.onNodeWithText(t).assertDoesNotExist()
    }
    @Test fun menu() { shot("menu", inCall(), "menu"); rule.onNodeWithText("звучит сейчас").assertExists() }
    @Test fun menuXl() = shot("menu-xl", inCall(), "menu", font = 2f)
    @Test fun history() = shot("history", ready(), "history")
    @Test fun historyDark() = shot("history-dark", ready(), "history", dark = true)
    @Test fun callDetail() {
        shot("call", ready(), "call:${call.id}")
        rule.onNodeWithText("Язык: иврит · определён сам").assertExists()
        rule.onNodeWithText("Расшифровка: есть · сразу во время разговора").assertExists()
        rule.onNodeWithText("Перевод: есть · на русский").assertExists()
    }
    /** A phrase the recognizer was unsure of says so in the history too. */
    @Test fun callWithADoubtfulPhrase() {
        val s = History.Session("20261224-123400", "call", now - 3_600_000, now - 3_500_000).apply {
            lines += History.Line(1, "other", 2.0, "שלום", "Здравствуйте.", true)
            lines += History.Line(2, "other", 6.0, "תודה רבה", "Большое спасибо.", true, doubt = true)
        }
        shot("call-doubt", ready().apply { history.clear(); history += s }, "call:${s.id}")
        rule.onAllNodesWithText("? не точно").assertCountEquals(1)
    }
    /** After «Расшифровать» in Russian: the labels say so, the Russian is shown as said, with no translation. */
    @Test fun callTranscribedInRussian() {
        val ru = History.Session("20261128-134900", "call", now - 3_600_000, now - 3_600_000 + 75_000).apply {
            lines += History.Line(1, "other", 2.0, "", "", true, "ru", "Привет, это я, звоню насчёт субботы.")
            lines += History.Line(2, "other", 6.0, "", "", true, "ru", "Вот и всё.")
            lang = "ru"; transcript = "recording"; target = ""
        }
        val st = ready().apply { history.clear(); history += ru }
        shot("call-russian", st, "call:${ru.id}")
        rule.onNodeWithText("Язык: русский · выбран тобой").assertExists()
        rule.onNodeWithText("Расшифровка: есть · по записи целиком").assertExists()
        rule.onNodeWithText("Перевод: нет").assertExists()
        rule.onNodeWithText("Привет, это я, звоню насчёт субботы.").assertExists()
    }
    private fun improvable(now: ImproveUi? = null) = ready().apply { exactOffered = true; exactReady = true; exactRam = true; improving = now }
    @Test fun improveOffered() = shot("improve", improvable(), "call:${call.id}")
    @Test fun improveRunning() = shot("improve-going", improvable(ImproveUi(call.id, 3, 12)), "call:${call.id}", dark = true)
    @Test fun improveHot() = shot("improve-hot", improvable(ImproveUi(call.id, 3, 12, app.tirgumlive.ImproveStop.HEAT)), "call:${call.id}", font = 1.3f)

    @Test fun callDetailDark() = shot("call-dark", ready(), "call:${call.id}", dark = true)
    /** The first page is seven rows; a pack that is here asks for nothing and has no row. */
    @Test fun settings() {
        val state = ready().apply { phoneReady = true }
        shot("settings", state, "settings")
        for (t in listOf("История", "Звонки", "Экран, язык, озвучка", "Хранение и запись", "Сообщить о проблеме", "О приложении", "Дополнительно")) rule.onNodeWithText(t).assertExists()
        rule.onNodeWithText("○ Разговоры не сохраняются · ○ звук не записывается · ○ журнал не ведётся").assertExists()
        for (t in listOf("Журнал", "Проверить разрешения", "Пакеты перевода", "Для отладки")) rule.onNodeWithText(t).assertDoesNotExist()
        state.phoneReady = false; rule.waitForIdle()
        rule.onNodeWithText("Пакеты перевода").assertExists()
        state.phoneReady = true; state.exactReady = true; rule.waitForIdle()
        rule.onNodeWithText("Пакеты перевода").assertExists()          // its 3.5 GB can still be freed
    }
    @Test fun settingsDark() = shot("settings-dark", ready(), "settings", dark = true)
    @Test fun settingsCalls() {
        shot("settings-calls", ready(), "settings/calls")
        rule.onNodeWithText("Остался 1 шаг.").assertExists()            // the pack
        rule.onNodeWithText("Остановить звук звонка").assertExists()
        // 0.53.0: no autostart; the floating «Ответить с Тиргумом» decides
        rule.onNodeWithText("Автозапуск на звонке").assertDoesNotExist()
        rule.onNodeWithText("Ответить с Тиргумом", substring = true).assertExists()
        // 10.12: the app is text only: nothing about my voice in a call; how the translation speaks to me stays
        for (t in listOf("Я говорю как", "Сказать себе")) rule.onNodeWithText(t).assertDoesNotExist()
        // 0.38.0: the Mac translates, the phone's gender of address went with the phone's translator
        rule.onNodeWithText("Ко мне обращаются как").assertDoesNotExist()
    }
    @Test fun settingsTranslation() {
        shot("settings-translation", ready(), "settings/translation")
        rule.onNodeWithText("Показывать иврит").assertExists()
        rule.onNodeWithText("Второй перевод").assertDoesNotExist()
        // 0.53.0: the trials are gone
        for (t in listOf("Три микрофона (проба)", "Направленный микрофон (проба)", "Способ вывода",
            "Собеседник, пока идёт озвучка")) rule.onNodeWithText(t).assertDoesNotExist()
    }

    /** The voice of one talk is turned on here while the talk goes on; before it the page says where. */
    @Test fun theVoiceIsTurnedOnInATalk() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions { override fun setPref(name: String, value: String) { got += "$name=$value" } }
        val state = ready()
        shot("settings-voice", state, "settings/translation", with = acts)
        rule.onNodeWithText("Читать перевод вслух").assertDoesNotExist()
        rule.onNodeWithText("Каждый разговор начинается без озвучки", substring = true).assertExists()
        state.session = SessionUi("mic", "Микрофон", now); rule.waitForIdle()
        rule.onNodeWithText("Читать перевод вслух").performScrollTo().performClick()
        assertEquals(listOf("speak_ru=true"), got)
    }

    /** What few people need is on one page and shows the value the user has, also one changed in an earlier version. */
    @Test fun settingsMore() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions {
            override fun knob(name: String) = "false"
            override fun ruVoices() = listOf("a", "b")
            override fun ruVoice(gender: String) = "a"
            override fun setPref(name: String, value: String) { got += "$name=$value" }
            override fun hearVoice(gender: String) { got += "hear $gender" }
        }
        val state = ready().apply { voiceVolume = "0.5"; overlayOn = false }
        shot("settings-more", state, "settings/more", with = acts)
        rule.onNodeWithContentDescription("Громкость озвучки: 50 %").assertExists()
        rule.onNodeWithContentDescription("Усиливать микрофон: выключено").assertExists()
        rule.onNodeWithContentDescription("Кружок поверх звонилки: выключено").assertExists()
        rule.onNodeWithText("Вести журнал").assertDoesNotExist()
        assertEquals("opening the page changes nothing", emptyList<String>(), got)
        // the sample is heard with the choice, but not over a talk
        rule.onNodeWithContentDescription("Голос для собеседницы 👩: Голос 1").performClick()
        rule.onNodeWithText("Голос 2").performClick()
        rule.waitForIdle()
        assertEquals(listOf("voice_f=b", "hear f"), got)
        state.session = SessionUi("mic", "Микрофон", now); rule.waitForIdle()
        rule.onNodeWithContentDescription("Голос для собеседника 👨: Голос 1").performClick()
        rule.onNodeWithText("Голос 2").performClick()
        rule.waitForIdle()
        assertEquals(listOf("voice_f=b", "hear f", "voice_m=b"), got)
    }
    /** Android may bring back a page of the version before the update. */
    @Test fun aPageOfAnEarlierVersion() {
        shot("settings-old-route", ready(), "settings/log")
        rule.onNodeWithText("Вести журнал").assertExists()
    }
    /** The history says why it is empty and leads to the switch. */
    @Test fun historyIsOff() {
        val state = ready().apply { history.clear() }
        shot("history-off", state, "history")
        rule.onNodeWithText("Новые разговоры не сохраняются").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Сохранять разговоры на телефоне").assertExists()
        rule.onNodeWithContentDescription("Назад").performClick(); rule.waitForIdle()
        state.keepTalks = true; rule.waitForIdle()
        rule.onNodeWithText("Новые разговоры не сохраняются").assertDoesNotExist()
    }
    @Test fun about() {
        shot("about", ready(), "about")
        rule.onNodeWithText("Ищу работу AI Engineer — пишите").assertExists()
        rule.onNodeWithText("igor.markin.se@gmail.com").assertExists()
    }
    @Test fun aboutXl() = shot("about-xl", ready(), "about", dark = true, font = 2f)

    /** All that the phone keeps is on one page: the text, the sound, the journal. Recording is asked about before it is on; what it takes is in words, a warning over 2 GB. */
    @Test fun storage() {
        var set = ""
        val with = object : AppActions by actions { override fun setPref(name: String, value: String) { set = "$name=$value" } }
        val s = ready().apply { sounds[call.id] = 2_100_000_000L; journal = true }
        shot("settings-storage", s, "settings/storage", with = with)
        rule.onNodeWithText("Сохранять разговоры на телефоне").assertExists()
        rule.onNodeWithContentDescription("Вести журнал: включено").assertExists()
        // three in one row
        val y = listOf("Сохранить", "Отправить", "Очистить").map { rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(1, y.distinct().size)
        rule.onNodeWithText("Записи занимают 2,10 ГБ", substring = true).assertExists()
        rule.onNodeWithText("Записывать звук разговоров").performClick()
        rule.onNodeWithText("Предупреди собеседников", substring = true).assertExists()
        assertEquals("", set)
        rule.onNodeWithText("Включить").performClick()
        assertEquals("record=true", set)
    }
    @Test fun callWithSound() {
        shot("call-sound", ready().apply { sounds[call.id] = 358_330L }, "call:${call.id}")
        rule.onNodeWithText("Звук разговора · 0,4 МБ").assertExists()
        rule.onNodeWithText("копию звука", substring = true).assertExists()
        val tops = listOf("Слушать", "Сохранить", "Поделиться").map { rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals("one row", 1, tops.distinct().size)
    }
    @Test fun callWithSoundXl() = shot("call-sound-xl", ready().apply { sounds[call.id] = 358_330L }, "call:${call.id}", dark = true, font = 2f)
    @Test fun cardsRecording() = shot("cards-recording", ready().apply { session = SessionUi("mic", "Микрофон", now); recording = true; phoneReady = true }, "home")

    /** The letter is on the screen in full; without the phrases ticked they leave it, and the button hands over the same text. */
    @Test fun report() {
        var sent = ""
        val with = object : AppActions by actions {
            override fun report() = app.tirgumlive.Report("0.57.0 (167)", "16 (API 36)", "Google Pixel 10 Pro", "Точный", "✓ Полный", 134,
                call.lines.map { it.original to it.ru }, "приложение 212 МБ, свободно 3,2 из 11,6 ГБ", startMs = call.startMs)
            override fun openMail(text: String, withSound: Boolean) { sent = text }
        }
        shot("report", ready(), "report", with = with)
        rule.onNodeWithText("Последний сеанс · ${day(call.startMs)}, ${time(call.startMs)} · 2 мин 14 с").assertExists()
        rule.onNodeWithText("Клиники и центр", substring = true).assertDoesNotExist()
        rule.onNodeWithText("✉ Открыть письмо").performClick()
        assertTrue("Сеанс: 2:14, фраз: 3" in sent && "Клиники" !in sent)
        rule.onNodeWithText("Приложить текст разговора (иврит и перевод)").performClick()
        rule.onNodeWithText("✉ Открыть письмо").performClick()
        assertTrue("Клиники" in sent)
        // the next letter starts without it
        rule.onNodeWithText("✉ Открыть письмо").performClick()
        assertTrue("Клиники" !in sent)
    }
    /** 0.19.3: «Очистить» asks first; the journal is no longer repeated in «Для отладки». */
    @Test fun clearJournalAsksFirst() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions { override fun clearLog() { got += "clear" } }
        rule.setContent { Frame(false, 1f) { TirgumApp(ready(), acts, "settings/storage") } }
        rule.onNodeWithText("Очистить").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), got)
        save("settings-journal-clear")
        rule.onNodeWithText("Очистить журнал?").assertExists()
        rule.onAllNodesWithText("Очистить")[1].performClick()
        rule.waitForIdle()
        assertEquals(listOf("clear"), got)
    }
    @Test fun debugHasNoJournal() {
        shot("debug-no-journal", ready(), "debug")
        rule.onNodeWithText("Сохранить").assertDoesNotExist()
    }
    @Test fun settingsXl() = shot("settings-xl", ready(), "settings", font = 2f)
    @Test fun setup() { shot("setup", firstRun(), "setup"); rule.onNodeWithText("Ты говоришь как").assertDoesNotExist(); rule.onNodeWithText("Связать").assertExists(); rule.onNodeWithText("Пробный звонок", substring = true).assertDoesNotExist() }
    /** «Всё готово» only when all six are done. */
    @Test fun setupCountsEveryStep() {
        val state = ready().apply { phoneReady = true; notificationsAllowed = false }
        rule.setContent { Frame(false, 1f) { TirgumApp(state, actions, "setup") } }
        rule.onNodeWithText("Остался 1 шаг.", substring = true).assertExists()
        state.notificationsAllowed = true
        rule.waitForIdle()
        rule.onNodeWithText("Всё готово.", substring = true).assertExists()
    }
    /** 0.20.2: the first run opens on setup alone; back and «Готово» go home instead of nowhere. */
    @Test fun firstSetupGoesBack() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions { override fun setupDone() { got += "done" } }
        rule.setContent { Frame(false, 1f) { TirgumApp(firstRun(), acts, "setup") } }
        rule.onNodeWithContentDescription("Назад").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Сначала скачай пакет перевода.").assertExists()
    }
    @Test fun setupDoneGoesHome() {
        val got = mutableListOf<String>()
        val acts = object : AppActions by actions { override fun setupDone() { got += "done" } }
        rule.setContent { Frame(false, 1f) { TirgumApp(firstRun(), acts, "setup") } }
        rule.onNodeWithText("Готово").performClick()
        rule.waitForIdle()
        assertEquals(listOf("done"), got)
        rule.onNodeWithText("Сначала скачай пакет перевода.").assertExists()
    }
    private fun guide(f: AppState.() -> Unit) = firstRun().apply { wifiOn = true; notificationsAllowed = true; developerOn = true; f() }
    private fun guide(name: String, step: Int, f: AppState.() -> Unit) { shot(name, guide(f), "pair"); rule.onNodeWithText("Шаг $step из 5").assertExists() }
    @Test fun guide1() { guide("guide-1", 1) { wifiOn = false; notificationsAllowed = false }; rule.onNodeWithText("Открыть настройки Wi‑Fi").assertExists() }
    @Test fun guide2() { guide("guide-2", 2) { developerOn = false }; rule.onNodeWithText("Не хочу включать").performClick(); rule.onNodeWithText("через микрофон", substring = true).assertExists() }
    @Test fun guide3() = guide("guide-3", 3) { pairing = Pairing.SEARCHING }
    @Test fun guide3Again() { guide("guide-3-again", 3) { callAccess = CallAccessUi.OFF }; rule.onNodeWithText("Код в этот раз не нужен", substring = true).assertExists() }
    /** 23.12: the call's screen promised a translation while the app had no sound of the call. */
    @Test fun callWithoutItsSound() {
        val s = inCall().apply { macMode = false; cards.clear(); wifiOn = true; developerOn = true; callAccess = CallAccessUi.OFF; callSoundLost = true }
        shot("live-no-sound", s, "live")
        rule.onNodeWithText("Перевод появится", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Включить").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Шаг 3 из 5").assertExists()
    }
    /** The sound is set up and yet nothing comes: the reason, and no promise. */
    @Test fun callWithSilenceInstead() {
        val s = inCall().apply { macMode = false; cards.clear(); wifiOn = true; developerOn = true; callAccess = CallAccessUi.READY }
        try {
            app.tirgumlive.MacLink.noSound = "Телефон не отдаёт звук звонка: тишина"
            shot("live-silent", s, "live")
            rule.onNodeWithText("Телефон не отдаёт звук звонка", substring = true).assertExists()
            rule.onNodeWithText("Перевод появится", substring = true).assertDoesNotExist()
        } finally { app.tirgumlive.MacLink.noSound = null }
        rule.waitForIdle()
        rule.onNodeWithText("Перевод появится", substring = true).assertExists()
    }
    @Test fun theCallSoundIsStoppedAndStartedAgain() {
        val got = mutableListOf<String>()
        val s = ready().apply { phoneReady = true; wifiOn = true; developerOn = true; callAccess = CallAccessUi.READY; session = null }
        shot("calls-stop", s, "settings/calls", with = object : AppActions {
            override fun stopCallAccess() { got += "stop"; s.callAccess = CallAccessUi.OFF; s.callSoundStopped = true }
            override fun startCallAccess() { got += "start"; s.callAccess = CallAccessUi.STARTING; s.callSoundStopped = false }
        })
        rule.onNodeWithText("Остановить звук звонка").performClick(); rule.waitForIdle()
        assertEquals("asked first", emptyList<String>(), got)
        rule.onNodeWithText("Остановить").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Остановить звук звонка").assertDoesNotExist()
        rule.onNodeWithText("Остановлен тобой", substring = true).performClick(); rule.waitForIdle()
        assertEquals(listOf("stop", "start"), got)
    }
    @Test fun homeWithoutTheCallSound() {
        val s = ready().apply { phoneReady = true; wifiOn = true; developerOn = true; callAccess = CallAccessUi.OFF; callSoundLost = true }
        shot("home-no-sound", s, "home")
        rule.onNodeWithText("Звук звонка выключен", substring = true).assertExists()
        s.callSoundLost = false; s.callAccess = CallAccessUi.READY; rule.waitForIdle()
        rule.onNodeWithText("Звук звонка выключен", substring = true).assertDoesNotExist()
        s.callAccess = CallAccessUi.OFF; s.route = "pair"; rule.waitForIdle()          // as Core opens it by itself
        rule.onNodeWithText("Включи звук звонка снова").assertExists()
    }
    /** 29.12: «Файл … в «Записях»» looked like a trouble and could not be put away. */
    @Test fun aNoteIsPutAway() {
        val s = ready().apply { phoneReady = true; note = "Файл tirgum-1.ogg в «Записях», папка Tirgum"; noteDone = note }
        shot("home-note-done", s, "home")
        rule.onNodeWithText("Файл", substring = true).assertExists()
        rule.onNodeWithContentDescription("Скрыть").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Файл", substring = true).assertDoesNotExist()
        assertEquals(null, s.note)
    }
    @Test fun guide4() = guide("guide-4", 4) { pairing = Pairing.ASK }
    @Test fun guide5Wait() = guide("guide-5-wait", 5) { pairing = Pairing.CHECKING }
    @Test fun guide5Failed() { guide("guide-5-failed", 5) { pairing = Pairing.FAILED; pairingError = "Окно с кодом закрылось. Открой его снова." }; rule.onNodeWithText("Попробовать ещё раз").assertExists() }
    @Test fun guide5Ready() { guide("guide-5-ready", 5) { callAccess = CallAccessUi.READY }; rule.onNodeWithText("✓ Звук звонка подключён").assertExists() }
    @Test fun guideXl() = shot("guide-xl", guide { }, "pair", font = 2f)

    /** Android 17 does not say whether the developer options are on: the user does, and can take it back. */
    @Test fun guide2Hidden() {
        val s = guide { developerOn = false; developerHidden = true }
        shot("guide-2-hidden", s, "pair", with = object : AppActions { override fun sayDeveloper(on: Boolean) { s.developerOn = on } })
        rule.onNodeWithText("Уже включён, дальше").performClick(); rule.onNodeWithText("Шаг 3 из 5").assertExists()
        rule.onNodeWithText("Такой настройки нет").performClick(); rule.onNodeWithText("Шаг 2 из 5").assertExists()
    }

    /** The phone moves the guide on, not a button: whatever was done outside the app counts. */
    @Test fun theGuideFollowsThePhone() {
        val s = firstRun()
        rule.setContent { Frame(false, 1f) { TirgumApp(s, actions, "pair") } }
        fun at(step: Int) { rule.waitForIdle(); rule.onNodeWithText("Шаг $step из 5").assertExists() }
        at(1); s.wifiOn = true; at(1); s.notificationsAllowed = true; at(2); s.developerOn = true; at(3)
        s.pairing = Pairing.SEARCHING; at(3); s.pairing = Pairing.ASK; at(4); s.pairing = Pairing.SEARCHING; at(3); s.pairing = Pairing.ASK
        s.pairing = Pairing.CHECKING; at(5); s.pairing = Pairing.FAILED; at(5); s.pairing = Pairing.IDLE; at(3)
        s.callAccess = CallAccessUi.STARTING; at(5); s.callAccess = CallAccessUi.READY; s.wifiOn = false; at(5)
    }

    @Test fun setupDark() = shot("setup-dark", firstRun(), "setup", dark = true)
    @Test fun debug() = shot("debug", ready().apply { metrics = "ввод выключен\nраспознавание 0.150 с на 1 с звука" }, "debug")

    @Test fun bubble() {
        rule.setContent { Frame(false, 1f) { Box(Modifier.fillMaxSize().background(Color(0xFF1B1C20))) { ReturnBubble(inCall(), {}, {}) } } }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Тиргум: вернуться к переводу звонка").assertExists()
        save("bubble")
    }

    /** Over the lock screen the call and its menu are open; every other page waits for the unlocking and shows nothing of itself. */
    @Test fun lockedPhone() {
        val routes = listOf("home", "live", "menu", "mac", "lab", "mics", "history", "call:${call.id}", "settings", "settings/calls",
            "packs", "about", "report", "setup", "pair", "debug", "a page of tomorrow")
        var asked = 0
        val acts = object : AppActions by actions { override fun unlock() { asked++ } }
        val st = inCall().apply { locked = true }
        val route = androidx.compose.runtime.mutableStateOf("menu")
        rule.setContent { Frame(false, 1f) { androidx.compose.runtime.key(route.value) { TirgumApp(st, acts, route.value) } } }
        for (r in routes) {
            asked = 0
            rule.runOnIdle { route.value = r }
            rule.waitForIdle()
            val open = r == "live" || r == "menu"
            rule.onAllNodesWithText(tr(R.string.locked)).assertCountEquals(if (open) 0 else 1)
            assertEquals(r, if (open) 0 else 1, asked)
        }
        rule.runOnIdle { route.value = "history" }
        rule.waitForIdle()
        save("locked")
        rule.onNodeWithText(tr(R.string.back_to_call)).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(tr(R.string.locked)).assertCountEquals(0)
        rule.runOnIdle { st.locked = false; route.value = "menu" }
        rule.waitForIdle()
        rule.runOnIdle { route.value = "history" }
        rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.history)).assertExists()
    }

    @Test fun theTextGoesWithTheSoundItWasKeptFor() {
        val st = ready().apply { call.forSound = true; sounds[call.id] = 1_000_000 }
        rule.setContent { Frame(false, 1f) { TirgumApp(st, actions, "call:${call.id}") } }
        rule.onNodeWithContentDescription(tr(R.string.more)).performClick()
        rule.onNodeWithText(tr(R.string.rec_delete)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.rec_delete_text_too)).assertExists()
    }

    @Test fun damagedTalksAreSaid() {
        var deleted = 0
        val acts = object : AppActions by actions { override fun deleteBroken() { deleted++ } }
        rule.setContent { Frame(false, 1f) { TirgumApp(ready().apply { brokenTalks = 2 }, acts, "history") } }
        rule.waitForIdle()
        save("history-broken")
        rule.onNodeWithText(tr(R.string.talks_broken, 2)).assertExists()
        rule.onNodeWithText(tr(R.string.talks_broken_delete)).performClick()
        rule.waitForIdle()
        assertEquals(0, deleted)
        rule.onNodeWithText(tr(R.string.delete)).performClick()
        assertEquals(1, deleted)
    }
}
