package io.klibs.core.project.service

class UnknownProjectTagsException(unknownTags: Set<String>) :
    IllegalArgumentException("Unknown project tags: ${unknownTags.joinToString { "\"$it\"" }}.")
