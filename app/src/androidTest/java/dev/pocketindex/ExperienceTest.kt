package dev.pocketindex

import android.content.Intent
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.Rule
import org.junit.Assert.*
import android.app.Application
import java.io.File

class ExperienceTest {
    @get:Rule val compose=createEmptyComposeRule()
    private fun screenshot(name:String) {
        val i=InstrumentationRegistry.getInstrumentation()
        i.waitForIdleSync()
        i.uiAutomation.takeScreenshot()?.let{image->
            val dir=File(i.targetContext.getExternalFilesDir(null),"qa").apply{mkdirs()}
            File(dir,name+".png").outputStream().use{image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        }
    }
    private fun settle(){compose.mainClock.advanceTimeBy(400);compose.waitForIdle()}
    @Test fun legacyVaultUpgradeDashboardRulesAndThemes(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val vault=Vault(app.noBackupFilesDir)
        val rows=JSONArray()
        val bytes=InstrumentationRegistry.getInstrumentation().context.assets.open("synthetic.pdf").use{it.readBytes()}
        vault.add(rows,"Synthetic passport.pdf","Identity","Sample for testing only",bytes)
        val row=rows.getJSONObject(0)
        row.put("title","Synthetic passport").put("ref","DEMO42").put("opened",System.currentTimeMillis())
        vault.save(rows)
        vault.state("experience",JSONObject())
        app.getSharedPreferences("appearance",0).edit().putString("theme","Light").commit()
        ActivityScenario.launch<Main>(Intent(app,Main::class.java)).use{scenario->
            scenario.onActivity{it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)}
            compose.onNodeWithText("PocketIndex").assertExists()
            compose.onNodeWithText("Recents").assertExists()
            compose.onNodeWithContentDescription("Synthetic passport").assertExists()
            compose.onNodeWithContentDescription("Settings").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Appearance").assertExists()
            screenshot("settings-light")
            compose.onNodeWithText("Appearance").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Dark").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            screenshot("appearance-dark")
            compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Organization rules").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.waitUntil(5_000){compose.onAllNodesWithText("Add rule",substring=true).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Add rule",substring=true).performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Rule name").performTextInput("Exclude test PDFs")
            compose.onNodeWithText("Value").performTextInput("Synthetic")
            compose.onNodeWithText("Save rule").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Search documents").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Name, number, reference or text").performTextInput("DEMO42")
            compose.onNodeWithText("Synthetic passport").assertDoesNotExist()
            compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithContentDescription("Settings").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Excluded items").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Synthetic passport").assertExists()
            compose.onNodeWithText("Include").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Search documents").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Name, number, reference or text").performTextInput("DEMO42")
            compose.onNodeWithText("Synthetic passport").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Synthetic passport").assertExists()
            compose.onNodeWithText("Sync",substring=true).assertExists()
            compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            screenshot("dashboard-dark")
        }
        assertEquals("Dark",app.getSharedPreferences("appearance",0).getString("theme",""))
        val reopened=Vault(app.noBackupFilesDir)
        assertEquals("DEMO42",reopened.entries.getJSONObject(0).getString("ref"))
        assertArrayEquals(bytes,reopened.get(reopened.entries.getJSONObject(0)))
        assertEquals(1,reopened.state("experience").getJSONObject("book").getJSONArray("rules").length())
    }
    @Test fun contentRecognitionAndLegacySettingsRetained(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val vault=Vault(app.noBackupFilesDir)
        val old=ImportRules(true,"Archive",".jpg")
        vault.setRules(old)
        val fresh=Vault(app.noBackupFilesDir)
        assertTrue(fresh.readRules().skipBooks)
        assertFalse(fresh.readRules().allows("photo.JPG"))
        val bytes=InstrumentationRegistry.getInstrumentation().context.assets.open("synthetic.pdf").use{it.readBytes()}
        Reader(bytes).use{assertTrue(it.scan().contains("TEST78421"))}
    }
    @Test fun reviewedConflictChoicesAndScanImport(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val bytes=InstrumentationRegistry.getInstrumentation().context.assets.open("synthetic.pdf").use{it.readBytes()}
        val fixture=File(app.cacheDir,"capture.pdf").apply{writeBytes(bytes)}
        ActivityScenario.launch<Main>(Intent(app,Main::class.java)).use{scenario->
            lateinit var vm:PocketModel
            scenario.onActivity{
                it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                vm=androidx.lifecycle.ViewModelProvider(it)[PocketModel::class.java]
                vm.rules=ImportRules(false,"","")
                vm.state.put("autoOcr",true)
                vm.importUris(listOf(android.net.Uri.fromFile(fixture)),true)
            }
            compose.waitUntil(30_000){vm.progress==null}
            compose.onNodeWithText("Recognized text").performScrollTo().assertExists()
            assertTrue(vm.current!!.getString("ocr").contains("TEST78421"))
            compose.runOnIdle{
                vm.uploadPlan=JSONObject().put("repo","PersonalBackup").put("rows",JSONArray().put(
                    JSONObject().put("id","synthetic").put("title","Synthetic passport").put("path","Tests/capture.pdf")
                        .put("status","conflict").put("choice","")
                ))
                vm.screen="upload-review"
            }
            settle()
            compose.onNodeWithText(" Apply reviewed sync").assertIsNotEnabled()
            compose.onNodeWithText("Choose…").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText("Keep both").performSemanticsAction(SemanticsActions.OnClick){it()};settle()
            compose.onNodeWithText(" Apply reviewed sync").assertIsEnabled()
            assertEquals("both",vm.uploadPlan!!.getJSONArray("rows").getJSONObject(0).getString("choice"))
            screenshot("sync-review")
        }
        fixture.delete()
    }
}
