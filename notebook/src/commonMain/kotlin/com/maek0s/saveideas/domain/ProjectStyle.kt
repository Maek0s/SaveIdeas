package com.maek0s.saveideas.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The icons a project can have. The names are stored, so they cannot change. */
@Serializable
enum class ProjectIcon {
    @SerialName("phone") Phone,
    @SerialName("computer") Computer,
    @SerialName("web") Web,
    @SerialName("code") Code,
    @SerialName("tools") Tools,
    @SerialName("calculator") Calculator,
    @SerialName("game") Game,
    @SerialName("book") Book,
    @SerialName("music") Music,
    @SerialName("camera") Camera,
    @SerialName("cart") Cart,
    @SerialName("home") Home,
}

/** The colors a project can have. The names are stored, so they cannot change. */
@Serializable
enum class ProjectColor {
    @SerialName("terracotta") Terracotta,
    @SerialName("violet") Violet,
    @SerialName("pink") Pink,
    @SerialName("olive") Olive,
    @SerialName("teal") Teal,
    @SerialName("brown") Brown,
    @SerialName("purple") Purple,
}

/** How the user tells a project apart. Without [color], the app chooses one. */
data class ProjectStyle(val icon: ProjectIcon? = null, val color: ProjectColor? = null)
