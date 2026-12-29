package com.familywardrobe.app.domain.weather

import kotlinx.serialization.Serializable

@Serializable
data class City(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double
)

val BuiltInCities: List<City> = listOf(
    City("beijing", "北京", 39.9042, 116.4074),
    City("shanghai", "上海", 31.2304, 121.4737),
    City("guangzhou", "广州", 23.1291, 113.2644),
    City("shenzhen", "深圳", 22.5431, 114.0579),
    City("hangzhou", "杭州", 30.2741, 120.1551),
    City("nanjing", "南京", 32.0603, 118.7969),
    City("suzhou", "苏州", 31.2989, 120.5853),
    City("chengdu", "成都", 30.5728, 104.0668),
    City("chongqing", "重庆", 29.5630, 106.5516),
    City("wuhan", "武汉", 30.5928, 114.3055),
    City("xian", "西安", 34.3416, 108.9398),
    City("changsha", "长沙", 28.2282, 112.9388),
    City("tianjin", "天津", 39.3434, 117.3616),
    City("zhengzhou", "郑州", 34.7466, 113.6254),
    City("jinan", "济南", 36.6512, 117.1201),
    City("qingdao", "青岛", 36.0671, 120.3826),
    City("xiamen", "厦门", 24.4798, 118.0894),
    City("fuzhou", "福州", 26.0745, 119.2965),
    City("kunming", "昆明", 25.0389, 102.7183),
    City("shenyang", "沈阳", 41.8057, 123.4315),
    City("harbin", "哈尔滨", 45.8038, 126.5349),
    City("changchun", "长春", 43.8171, 125.3235),
    City("shijiazhuang", "石家庄", 38.0428, 114.5149),
    City("nanchang", "南昌", 28.6820, 115.8579),
    City("hefei", "合肥", 31.8206, 117.2272),
    City("guiyang", "贵阳", 26.6470, 106.6302),
    City("nanning", "南宁", 22.8170, 108.3665),
    City("haikou", "海口", 20.0440, 110.1999),
    City("taiyuan", "太原", 37.8706, 112.5489),
    City("urumqi", "乌鲁木齐", 43.8256, 87.6168)
)

@Serializable
data class DailyForecast(
    val date: String,
    val weatherCode: Int,
    val minC: Double,
    val maxC: Double
)

@Serializable
data class WeatherSnapshot(
    val city: City,
    val currentTempC: Double,
    val feelsLikeC: Double,
    val weatherCode: Int,
    val daily: List<DailyForecast> = emptyList(),
    val fetchedAt: Long
)

fun weatherLabel(code: Int): String = when (code) {
    0 -> "晴"
    1, 2 -> "多云"
    3 -> "阴"
    45, 48 -> "雾"
    51, 53, 55, 56, 57 -> "毛毛雨"
    61, 63, 65, 66, 67 -> "雨"
    71, 73, 75, 77 -> "雪"
    80, 81, 82 -> "阵雨"
    85, 86 -> "阵雪"
    95, 96, 99 -> "雷雨"
    else -> "天气变化"
}

fun City.displayName(): String = name
