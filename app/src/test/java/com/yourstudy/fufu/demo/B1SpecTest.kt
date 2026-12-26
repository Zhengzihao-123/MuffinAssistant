package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.image.CoordinateMapper
import org.junit.Assert.assertEquals
import org.junit.Test

/** B1 坐标映射基础单测（纯 JVM 可跑，不依赖 Android Framework） */
class B1SpecTest {

    @Test
    fun coordinateMapper_identityAtBaseline() {
        assertEquals(1f, CoordinateMapper.scaleX(720), 1e-6f)
        assertEquals(1f, CoordinateMapper.scaleY(1280), 1e-6f)
        assertEquals(360f, CoordinateMapper.mapX(360f, 720), 1e-6f)
        assertEquals(930f, CoordinateMapper.mapY(930f, 1280), 1e-6f)
    }

    @Test
    fun coordinateMapper_scalesProportionally() {
        assertEquals(1.5f, CoordinateMapper.scaleX(1080), 1e-6f)
        assertEquals(1.5f, CoordinateMapper.scaleY(1920), 1e-6f)
        assertEquals(540f, CoordinateMapper.mapX(360f, 1080), 1e-6f)
        assertEquals(1395f, CoordinateMapper.mapY(930f, 1920), 1e-6f)
    }
}
