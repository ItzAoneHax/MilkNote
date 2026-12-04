package com.milknote.app.ui.writer

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.theme.MilkTheme
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * MathQuill DOM 几何诊断:cos 括号、分式线、根式线在正常排版范围内。
 * 只用于设备测试;生产 UI 不展示任何几何/调试内容。
 */
class MathQuillEditorGeometryTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun blankPanelTapBlursFormulaAndKeepsLatex() {
        val controller = MathQuillEditorController()
        val ready = AtomicBoolean(false)
        val latex = mutableStateOf("")
        rule.setContent {
            MilkTheme {
                MilkCenterPanel(title = "公式", onDismiss = {}) {
                    MathQuillEditor(
                        latex = latex.value,
                        controller = controller,
                        modifier = Modifier.height(112.dp),
                        onLatexChange = { latex.value = it },
                        onReady = { ready.set(true) },
                    )
                    Spacer(Modifier.fillMaxWidth().height(56.dp).testTag("formula-blank"))
                }
            }
        }

        val input = rule.onNodeWithTag("function-graph-input")
        fun inputState() = input.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        rule.waitUntil(6_000) { ready.get() }
        rule.runOnIdle { controller.typedText("x") }
        rule.waitUntil(6_000) { inputState().contains("focused") && latex.value == "x" }

        rule.onNodeWithTag("formula-blank").performTouchInput { click() }
        rule.waitUntil(6_000) { inputState() == "ready" }
        rule.runOnIdle { assertEquals("x", latex.value) }
    }

    @Test
    fun `cos 括号几何不越界`() {
        val geometry = renderAndReadGeometry("\\cos") { controller ->
            controller.symbol("cos")
            controller.typedText("x")
        }
        Log.i("MQGEO", "cos=$geometry")
        val font = geometry.getDouble("fontSize")
        val root = geometry.getJSONObject("root")
        assertTrue("fontSize should be positive", font > 0.0)
        val parens = objects(geometry, "parens")
        assertTrue("cos 应生成括号: $geometry", parens.size >= 2)
        parens.forEach { p ->
            val h = p.getDouble("h")
            val y = p.getDouble("y")
            assertTrue("括号高度异常: $p", h <= font * 4.5)
            assertTrue("括号顶部越界: $p", y >= root.getDouble("y") - font * 2)
            assertTrue(
                "括号底部越界: $p",
                y + h <= root.getDouble("y") + root.getDouble("h") + font * 2,
            )
        }
        assertTrue("cos 应生成 operator 节点", objects(geometry, "operators").isNotEmpty())
    }

    @Test
    fun `分式线几何在字号合理范围`() {
        val geometry = renderAndReadGeometry("\\frac") { controller ->
            controller.symbol("frac")
            controller.typedText("1")
        }
        Log.i("MQGEO", "frac=$geometry")
        val font = geometry.getDouble("fontSize")
        val fractions = objects(geometry, "fractions")
        assertTrue("应生成分式", fractions.isNotEmpty())
        fractions.forEach { f ->
            assertTrue("分式高度异常: $f", f.getDouble("h") <= font * 6.0)
        }
    }

    @Test
    fun `根式线几何在字号合理范围`() {
        val geometry = renderAndReadGeometry("\\sqrt") { controller ->
            controller.symbol("sqrt")
            controller.typedText("x")
        }
        Log.i("MQGEO", "sqrt=$geometry")
        val font = geometry.getDouble("fontSize")
        val stems = objects(geometry, "sqrtStems")
        assertTrue("应生成根式", stems.isNotEmpty())
        stems.forEach { s ->
            assertTrue("根式高度异常: $s", s.getDouble("h") <= font * 6.0)
        }
    }

    private fun renderAndReadGeometry(
        expectedLatex: String,
        setup: (MathQuillEditorController) -> Unit,
    ): JSONObject {
        val controller = MathQuillEditorController()
        val ready = AtomicBoolean(false)
        val text = mutableStateOf("")
        rule.setContent {
            MilkTheme {
                MathQuillEditor(
                    latex = text.value,
                    controller = controller,
                    onLatexChange = { text.value = it },
                    onReady = { ready.set(true) },
                )
            }
        }
        rule.waitUntil(6_000) { ready.get() }
        rule.runOnIdle { setup(controller) }
        rule.waitUntil(6_000) {
            runCatching { text.value.contains(expectedLatex) }.getOrDefault(false)
        }
        val result = AtomicReference<String?>(null)
        rule.runOnIdle {
            controller.requestGeometry { result.set(it) }
        }
        rule.waitUntil(5_000) { result.get() != null }
        val encoded = result.get()!!.trim()
        val raw = (JSONTokener(encoded).nextValue() as? String) ?: encoded
        return JSONObject(raw)
    }

    private fun objects(json: JSONObject, name: String): List<JSONObject> {
        val array = json.optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).map { array.getJSONObject(it) }
    }
}
