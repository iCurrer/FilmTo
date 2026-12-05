package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 库存数量输入的边界（D55）。 */
class InventoryQuantityTest {

    @Test
    fun `入库只接受一到九千九百九十九`() {
        assertNull(InventoryQuantity.purchase("0"))
        assertEquals(1, InventoryQuantity.purchase("1"))
        assertEquals(9_999, InventoryQuantity.purchase(" 9999 "))
        assertNull(InventoryQuantity.purchase("10000"))
    }

    @Test
    fun `盘点允许归零但不接受负数`() {
        assertEquals(0, InventoryQuantity.remaining("0"))
        assertEquals(12, InventoryQuantity.remaining(" 12 "))
        assertNull(InventoryQuantity.remaining("-1"))
    }

    @Test
    fun `非数字与小数都不被静默截断`() {
        assertNull(InventoryQuantity.purchase("abc"))
        assertNull(InventoryQuantity.purchase("1.5"))
        assertNull(InventoryQuantity.remaining(""))
    }
}
