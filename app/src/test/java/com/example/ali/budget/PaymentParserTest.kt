package com.example.ali.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class PaymentParserTest {
    private val kaspi = "kz.kaspi.mobile"
    private val gwallet = "com.google.android.apps.walletnfcrel"

    @Test fun kaspiPurchase() {
        val p = PaymentParser.parse("Покупка 1 500 ₸ SPEEDMART", kaspi)!!
        assertEquals(1500.0, p.amount, 0.001); assertEquals("KZT", p.currency); assertFalse(p.isIncome)
        assertEquals("SPEEDMART", p.merchant)
    }

    @Test fun myrComma() {
        val p = PaymentParser.parse("Оплата 15,90 MYR в 99 SPEED MART", kaspi)!!
        assertEquals(15.90, p.amount, 0.001); assertEquals("MYR", p.currency); assertFalse(p.isIncome)
        assertEquals("99 SPEED MART", p.merchant)
    }

    @Test fun topUp() {
        val p = PaymentParser.parse("Пополнение 100 000 ₸", kaspi)!!
        assertEquals(100000.0, p.amount, 0.001); assertTrue(p.isIncome)
    }

    @Test fun walletEnglish() {
        val p = PaymentParser.parse("You paid RM12.50 at 7-Eleven", gwallet)!!
        assertEquals(12.5, p.amount, 0.001); assertEquals("MYR", p.currency); assertFalse(p.isIncome)
        assertEquals("7-Eleven", p.merchant)
    }

    @Test fun walletNoKeyword() {
        val p = PaymentParser.parse("7-Eleven\nRM 8.40", gwallet)!!
        assertEquals(8.4, p.amount, 0.001); assertFalse(p.isIncome)
    }

    @Test fun balanceIsNotAmount() {
        val p = PaymentParser.parse("Покупка 2 300 ₸ MAGNUM. Доступно 54 120 ₸", kaspi)!!
        assertEquals(2300.0, p.amount, 0.001); assertEquals("MAGNUM", p.merchant)
    }

    @Test fun transferFromIsIncome() {
        assertTrue(PaymentParser.parse("Перевод от Алишер Т. 5 000 ₸", kaspi)!!.isIncome)
        assertFalse(PaymentParser.parse("Перевод 345 ₸ Алишер Т.", kaspi)!!.isIncome)
    }

    @Test fun refundAndCodes() {
        assertTrue(PaymentParser.parse("Возврат 1 200 ₸ от Wildberries", kaspi)!!.isIncome)
        assertNull(PaymentParser.parse("Код подтверждения 4821", kaspi))
        assertNull(PaymentParser.parse("Скидки до 50% в Kaspi Магазине", kaspi))
    }

    @Test fun thousandsWithComma() {
        assertEquals(1500.0, PaymentParser.parse("Payment RM1,500.00 to Landlord", "com.maybank2u.life")!!.amount, 0.001)
    }
}
