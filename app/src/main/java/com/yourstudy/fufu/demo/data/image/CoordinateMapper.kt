package com.yourstudy.fufu.demo.data.image

/**
 * 基准坐标映射（B1）：脚本里的手写坐标以 720x1280 为基准存放，
 * 执行时按实际截图尺寸逐轴缩放。基线分辨率下乘子=1，行为不变。
 * 注意：模板命中的中心点已是设备像素，禁止再走本映射（会双重变换）。
 */
object CoordinateMapper {
    const val BASE_WIDTH = 720f
    const val BASE_HEIGHT = 1280f

    fun scaleX(actualWidth: Int): Float = actualWidth / BASE_WIDTH
    fun scaleY(actualHeight: Int): Float = actualHeight / BASE_HEIGHT

    fun mapX(x: Float, actualWidth: Int): Float = x * scaleX(actualWidth)
    fun mapY(y: Float, actualHeight: Int): Float = y * scaleY(actualHeight)

    /** 相对于 720 基准宽度的模板等比缩放因子；720px 设备严格返回 1.0f 以跳过 resize。 */
    fun assetScale(actualWidth: Int): Float = if (actualWidth <= 0) 1f else actualWidth / BASE_WIDTH
}
