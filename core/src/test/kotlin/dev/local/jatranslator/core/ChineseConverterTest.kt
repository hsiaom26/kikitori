package dev.local.jatranslator.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ChineseConverterTest {
    private val converter = ChineseConverter()

    @Test
    fun oneToManyCharacters() {
        val cases = listOf(
            "皇后在后面。" to "皇后在後面。",
            "头发很长，发现了问题。" to "頭髮很長，發現了問題。",
            "他干净地干完了活。" to "他乾淨地幹完了活。",
            "这只猫只吃鱼。" to "這隻貓只吃魚。",
            "面条在桌子上面。" to "麵條在桌子上面。",
            "冰箱里还留着蔬菜。" to "冰箱裡還留著蔬菜。",
            "我们的计划里有几公里的路。" to "我們的計劃裡有幾公里的路。",
        )
        assertEquals(cases.map { it.second }, cases.map { converter.toTaiwanTraditional(it.first) })
    }

    /** 只轉字形，不換成台灣用語 */
    @Test
    fun keepsWording() = assertEquals("註冊頻道，喜歡視頻", converter.toTaiwanTraditional("注册频道，喜欢视频"))
}
