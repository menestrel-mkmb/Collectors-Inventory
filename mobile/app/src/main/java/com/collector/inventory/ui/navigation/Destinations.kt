package com.collector.inventory.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object StartRoute

@Serializable
data object TypesRoute

@Serializable
data class CatalogRoute(val typeId: Int)

@Serializable
data class TypeEditorRoute(val typeId: Int)

@Serializable
data class ItemFormNewRoute(val typeId: Int)

@Serializable
data class ItemFormEditRoute(val itemId: Int)
