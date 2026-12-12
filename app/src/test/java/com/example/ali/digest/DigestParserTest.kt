package com.example.ali.digest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestParserTest {
    private val raw = """
Вот новости:
Малайзия || Малайзия увеличила экспорт микросхем на 12%. || thestar.com.my || https://www.thestar.com.my/a || папа
Китай || Пекин запустил новую программу стипендий. || xinhuanet.com || https://xinhuanet.com/b || -
- ИИ || Google выпустил новую модель. || blog.google || https://blog.google/c || -
**Скидки** || Spotify снизил цену для студентов. || spotify.com || - || -
мусор без разделителей
""".trimIndent()

    @Test fun parsesLines() {
        val items = DigestParser.parse(raw)
        assertEquals(4, items.size)
        assertEquals("Малайзия", items[0].topic)
        assertEquals("ИИ", items[2].topic)
        assertEquals("Скидки", items[3].topic)
        assertEquals("https://www.thestar.com.my/a", items[0].url)
    }

    @Test fun exactlyOneDad() {
        val items = DigestParser.parse(raw)
        assertEquals(1, items.count { it.forDad })
        assertTrue(items[0].forDad)
    }

    @Test fun searchSourceWins() {
        val items = DigestParser.parse(raw, listOf("thestar.com.my" to "https://redirect/1", "spotify.com" to "https://redirect/2"))
        assertEquals("https://redirect/1", items[0].url)
        assertEquals("https://redirect/2", items[3].url)
        assertEquals("https://xinhuanet.com/b", items[1].url)
    }

    @Test fun picksDadWhenMissing() {
        val r = "Китай || Новость про кино. || a.com || https://a.com || -\nМалайзия || Экспорт пальмового масла вырос. || b.com || https://b.com || -"
        val items = DigestParser.parse(r)
        assertEquals(listOf(false, true), items.map { it.forDad })
    }

    @Test fun multipleDadsReduced() {
        val r = "A || Первая новость тут. || a || - || папа\nB || Вторая новость тут. || b || - || папа"
        assertEquals(listOf(true, false), DigestParser.parse(r).map { it.forDad })
    }

    @Test fun roundTrip() {
        val items = DigestParser.parse(raw)
        assertEquals(items, DigestParser.decode(DigestParser.encode(items)))
        assertEquals(emptyList<DigestItem>(), DigestParser.decode(null))
    }

    @Test fun emptyAnswer() {
        assertEquals(0, DigestParser.parse("Не удалось найти новости.").size)
    }
}
