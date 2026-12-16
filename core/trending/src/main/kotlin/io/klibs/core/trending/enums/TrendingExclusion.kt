package io.klibs.core.trending.enums

/** Why a project is left out of a trending day. [key] is stored in `trending_day.exclusions`. */
enum class TrendingExclusion(val key: String) {
    HIDDEN("hidden"),
    ARCHIVED("archived"),
    UNREACHABLE("unreachable"),

    /** The repository backs several projects, so its stars can't be attributed to one of them. */
    SHARED_REPO("shared_repo"),

    /** Never fetched successfully. */
    NO_DATA("no_data"),

    /** The score or its window is too old for the day being ranked. */
    STALE("stale"),

    /** Not enough history before the window for the past windows. */
    TOO_YOUNG("too_young"),
}
