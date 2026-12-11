package com.nominori.helpdesk.web

import org.springframework.data.domain.Page

/** Paged list response of the internal API: `{ items, page, size, total }`, page is zero-based. */
data class PageDto<T>(
    val items: List<T>,
    val page: Int,
    val size: Int,
    val total: Long,
)

fun <E : Any, T> Page<E>.toPageDto(map: (E) -> T): PageDto<T> = PageDto(content.map(map), number, size, totalElements)
