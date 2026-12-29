package com.familywardrobe.app.domain.model

const val ALL_MEMBERS_ID = "ALL"

object ItemStatus {
    const val IN_USE = "IN_USE"
    const val STORAGE = "STORAGE"
    const val LAUNDRY = "LAUNDRY"
    const val SOLD = "SOLD"
    const val ARCHIVED = "ARCHIVED"

    val all = setOf(IN_USE, STORAGE, LAUNDRY, SOLD, ARCHIVED)
    val recommendable = setOf(IN_USE, STORAGE)
    val inWardrobe = setOf(IN_USE, STORAGE, LAUNDRY)

    fun label(code: String): String = when (code) {
        IN_USE -> "常穿"
        STORAGE -> "收纳"
        LAUNDRY -> "待洗"
        SOLD -> "已出售"
        ARCHIVED -> "已归档"
        else -> "未分类"
    }
}

object CaptureStatus {
    const val PENDING = "PENDING"
    const val PROCESSING = "PROCESSING"
    const val NEEDS_CONFIRM = "NEEDS_CONFIRM"
    const val SAVED = "SAVED"
    const val FAILED = "FAILED"
    const val DISCARDED = "DISCARDED"

    fun label(code: String): String = when (code) {
        PENDING -> "待处理"
        PROCESSING -> "识别中"
        NEEDS_CONFIRM -> "待确认"
        SAVED -> "已入库"
        FAILED -> "处理失败"
        DISCARDED -> "已丢弃"
        else -> code
    }
}

object Categories {
    const val TOP = "TOP"
    const val BOTTOM = "BOTTOM"
    const val DRESS = "DRESS"
    const val OUTERWEAR = "OUTERWEAR"
    const val SHOES = "SHOES"
    const val ACCESSORY = "ACCESSORY"
    const val OTHER = "OTHER"

    val all = listOf(TOP, BOTTOM, DRESS, OUTERWEAR, SHOES, ACCESSORY, OTHER)
    val set = all.toSet()

    fun label(code: String?): String = when (code) {
        TOP -> "上装"
        BOTTOM -> "下装"
        DRESS -> "连衣裙/套装"
        OUTERWEAR -> "外套"
        SHOES -> "鞋"
        ACCESSORY -> "配饰"
        OTHER -> "其他"
        else -> "未分类"
    }
}

object Seasons {
    const val SPRING = "SPRING"
    const val SUMMER = "SUMMER"
    const val AUTUMN = "AUTUMN"
    const val WINTER = "WINTER"
    const val ALL_SEASON = "ALL_SEASON"

    val all = listOf(SPRING, SUMMER, AUTUMN, WINTER, ALL_SEASON)
    val set = all.toSet()

    fun label(code: String): String = when (code) {
        SPRING -> "春"
        SUMMER -> "夏"
        AUTUMN -> "秋"
        WINTER -> "冬"
        ALL_SEASON -> "四季"
        else -> "未知"
    }

    fun forMonth(month: Int): String = when (month) {
        3, 4, 5 -> SPRING
        6, 7, 8 -> SUMMER
        9, 10, 11 -> AUTUMN
        else -> WINTER
    }
}

object Feedback {
    const val LIKED = "LIKED"
    const val TOO_HOT = "TOO_HOT"
    const val TOO_COLD = "TOO_COLD"
    const val NOT_SUITABLE = "NOT_SUITABLE"
    const val REJECTED = "REJECTED"

    val all = listOf(LIKED, TOO_HOT, TOO_COLD, NOT_SUITABLE, REJECTED)
    val set = all.toSet()

    fun label(code: String?): String = when (code) {
        LIKED -> "喜欢"
        TOO_HOT -> "太热"
        TOO_COLD -> "太冷"
        NOT_SUITABLE -> "不合适"
        REJECTED -> "换一套"
        else -> ""
    }
}

object FactCategory {
    const val PREFERENCE = "PREFERENCE"
    const val CONSTRAINT = "CONSTRAINT"
    const val HABIT = "HABIT"
    const val OTHER = "OTHER"

    val all = listOf(PREFERENCE, CONSTRAINT, HABIT, OTHER)
    val set = all.toSet()

    fun label(code: String): String = when (code) {
        PREFERENCE -> "偏好"
        CONSTRAINT -> "避雷/限制"
        HABIT -> "习惯"
        OTHER -> "其他"
        else -> "其他"
    }
}

object MessageRole {
    const val USER = "USER"
    const val ASSISTANT = "ASSISTANT"
    const val ACTION = "ACTION"
}

object MessageStatus {
    const val IN_PROGRESS = "IN_PROGRESS"
    const val COMPLETE = "COMPLETE"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

object ToolStatus {
    const val OK = "OK"
    const val ERROR = "ERROR"
    const val UNDONE = "UNDONE"
}

object WarmthPreference {
    const val COLD_SENSITIVE = "COLD_SENSITIVE"
    const val HOT_SENSITIVE = "HOT_SENSITIVE"
    const val NORMAL = "NORMAL"

    val all = listOf(COLD_SENSITIVE, NORMAL, HOT_SENSITIVE)

    fun label(code: String?): String = when (code) {
        COLD_SENSITIVE -> "比较怕冷"
        HOT_SENSITIVE -> "比较怕热"
        NORMAL -> "体感适中"
        else -> "未设置"
    }
}
