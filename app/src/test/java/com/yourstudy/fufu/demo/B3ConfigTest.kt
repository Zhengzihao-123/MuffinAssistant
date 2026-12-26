package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class B3ConfigTest {
    @Test
    fun muffinConfig_b3Defaults() {
        val cfg = MuffinConfig()
        assertEquals(0, cfg.mijingStaminaBuyCount)
        assertTrue(cfg.doElong)
        assertTrue(cfg.doElongMatch)
        assertTrue(cfg.doMijing)
        assertTrue(cfg.doMijingStaminaBuy)
    }
}
