package io.klibs.core.trending.enums

enum class TrendingDayStatus {
    PUBLISHED,

    /** Too few candidates had fresh data. Entries are empty and the API keeps serving the last published day. */
    INSUFFICIENT_COVERAGE,
}
