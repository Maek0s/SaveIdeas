package com.maek0s.saveideas.ui

import com.maek0s.saveideas.domain.ProjectFilter

// Saveable form of ProjectFilter: null = all ideas, NO_PROJECT = ideas without a project, else a project id.
private const val NO_PROJECT = ""

internal fun projectFilterOf(key: String?): ProjectFilter = when (key) {
    null -> ProjectFilter.All
    NO_PROJECT -> ProjectFilter.Unassigned
    else -> ProjectFilter.Only(key)
}

internal fun ProjectFilter.key(): String? = when (this) {
    ProjectFilter.All -> null
    ProjectFilter.Unassigned -> NO_PROJECT
    is ProjectFilter.Only -> projectId
}
