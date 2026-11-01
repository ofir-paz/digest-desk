package com.ofirpaz.digestdesk.feature.library

import com.ofirpaz.digestdesk.core.model.LibraryFilter
import com.ofirpaz.digestdesk.core.model.LibraryMonth

/** Everything the library screen shows. The screen itself holds no state. */
public data class LibraryUiState(
    /** True while the encrypted storage is opening. Shows a skeleton, never a blocking spinner. */
    public val loading: Boolean = true,
    public val query: String = "",
    public val searchOpen: Boolean = false,
    public val filter: LibraryFilter = LibraryFilter.All,
    /** The editions that pass the filter and search, grouped by month, newest first. */
    public val months: List<LibraryMonth> = emptyList(),
    /** Every stored edition, ignoring filter and search. Tells an empty library from "no match". */
    public val totalEditions: Int = 0,
    public val message: String? = null,
    public val importing: Boolean = false,
    /** The encrypted storage could not be opened. */
    public val storageError: Boolean = false,
) {
    public val shownEditions: Int get() = months.sumOf { it.editions.size }
}
