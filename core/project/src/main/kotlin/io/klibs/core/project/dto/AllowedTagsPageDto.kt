package io.klibs.core.project.dto

data class AllowedTagsPageDto(val tags: List<AllowedTag>, val page: Int, val hasNextPage: Boolean)
