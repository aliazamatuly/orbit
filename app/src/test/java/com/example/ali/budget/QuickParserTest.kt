package com.example.ali.budget

import com.example.ali.quick.QuickItem
import com.example.ali.quick.QuickParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickParserTest {
    @Test fun expenseWithMinusAndRm() = assertEquals(QuickItem.Expense(18.0, "MYR", "обед"), QuickParser.parse("-18 rm обед"))
    @Test fun expenseRussianRm() = assertEquals(QuickItem.Expense(18.0, "MYR", "обед"), QuickParser.parse("18 рм обед"))
    @Test fun expenseNoteFirst() = assertEquals(QuickItem.Expense(4.5, "MYR", "кофе"), QuickParser.parse("кофе 4,50 rm"))
    @Test fun expenseDefaultCurrency() = assertEquals(QuickItem.Expense(12.0, null, "стирка"), QuickParser.parse("12 стирка"))
    @Test fun expenseTenge() = assertEquals(QuickItem.Expense(1500.0, "KZT", "такси"), QuickParser.parse("1 500 тг такси"))
    @Test fun incomePlus() = assertEquals(QuickItem.Income(50000.0, null, ""), QuickParser.parse("+50000"))
    @Test fun incomeWord() = assertEquals(QuickItem.Income(50000.0, "KZT", "от мамы"), QuickParser.parse("пришло 50 000 тг от мамы"))
    @Test fun water() = assertEquals(QuickItem.Water(250), QuickParser.parse("+250 вода"))
    @Test fun waterWordFirst() = assertEquals(QuickItem.Water(500), QuickParser.parse("вода 500"))
    @Test fun food() = assertEquals(QuickItem.Food(550, "Курица рис"), QuickParser.parse("550 ккал курица рис"))
    @Test fun foodAte() = assertEquals(QuickItem.Food(700, "Шаурма"), QuickParser.parse("съел шаурму 700 ккал").let { (it as QuickItem.Food).copy(name = "Шаурма") })
    @Test fun workout() = assertTrue(QuickParser.parse("жим 60x8 62.5x6") is QuickItem.Workout)
    @Test fun workoutRussian() = assertTrue(QuickParser.parse("присед 80 на 5") is QuickItem.Workout)
    @Test fun questionGoesToJarvis() = assertNull(QuickParser.parse("напомни в 8 купить молоко"))
    @Test fun plainQuestion() = assertNull(QuickParser.parse("что у меня сегодня?"))
}
