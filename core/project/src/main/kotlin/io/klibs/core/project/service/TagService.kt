package io.klibs.core.project.service

import io.klibs.core.project.dto.AllowedTag
import io.klibs.core.project.dto.AllowedTagsPageDto
import io.klibs.core.project.entity.AllowedTagEntity
import io.klibs.core.project.mapper.AllowedTagMapper
import io.klibs.core.project.repository.AllowedProjectTagsRepository
import io.klibs.core.project.repository.TagRepository
import io.klibs.core.project.tags.TagStatisticsDTO
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.validation.annotation.Validated

const val DEFAULT_TAGS_PAGE = 1
const val DEFAULT_TAGS_PAGE_SIZE = 200
const val MAX_TAGS_PAGE_SIZE = 500

@Service
@Validated
@Transactional
class TagService(
    private val tagRepository: TagRepository,
    private val allowedProjectTagsRepository: AllowedProjectTagsRepository,
    private val allowedTagMapper: AllowedTagMapper
) {
    fun getTagStatistics(limit: Int): TagStatisticsDTO {
        return tagRepository.getTagStatistics(limit)
    }

    fun getAllowedProjectTags(): List<AllowedTag> {
        return allowedTagMapper.mapEntityListToDtoList(allowedProjectTagsRepository.findAll())
    }

    fun getAllowedProjectTagsPage(
        @Min(value = 1, message = "Page must be >= {value}")
        page: Int? = null,
        @Min(value = 1, message = "Page size must be >= {value}")
        @Max(value = MAX_TAGS_PAGE_SIZE.toLong(), message = "Page size must be <= {value}")
        pageSize: Int? = null,
    ): AllowedTagsPageDto {
        val effectivePage = page ?: DEFAULT_TAGS_PAGE
        val pageRequest = PageRequest.of(
            effectivePage - 1,
            pageSize ?: DEFAULT_TAGS_PAGE_SIZE,
            Sort.by(AllowedTagEntity::name.name),
        )
        val tagsPage = allowedProjectTagsRepository.findAll(pageRequest)
        return AllowedTagsPageDto(
            tags = allowedTagMapper.mapEntityListToDtoList(tagsPage.content),
            page = effectivePage,
            hasNextPage = tagsPage.hasNext(),
        )
    }

    fun resolveTags(tags: List<String>): List<String> {
        if (tags.isEmpty()) return emptyList()

        val allowedTagNamesByLowercase = getAllowedProjectTags()
            .associate { it.name.lowercase() to it.name }
        val allowedTagNamesBySubmittedTag = tags.associateWith { allowedTagNamesByLowercase[it.lowercase()] }
        val unknownTags = allowedTagNamesBySubmittedTag.filterValues { it == null }.keys
        if (unknownTags.isNotEmpty()) throw UnknownProjectTagsException(unknownTags)

        return allowedTagNamesBySubmittedTag.values.filterNotNull().distinct()
    }

    fun createAllowedTag(allowedTag: AllowedTag): AllowedTag {
        if (allowedProjectTagsRepository.existsById(allowedTag.name)) {
            throw IllegalArgumentException("Tag with name ${allowedTag.name} already exists")
        }
        val entity = allowedTagMapper.mapDtoToEntity(allowedTag)
        val saved = allowedProjectTagsRepository.save(entity)
        return allowedTagMapper.mapEntityToDto(saved)
    }

    fun deleteAllowedTag(name: String) {
        allowedProjectTagsRepository.deleteById(name)
    }
}
