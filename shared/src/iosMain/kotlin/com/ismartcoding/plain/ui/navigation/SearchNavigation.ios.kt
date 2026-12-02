package com.ismartcoding.plain.ui.navigation

import androidx.navigation.NavType
import androidx.savedstate.SavedState
import com.ismartcoding.plain.ui.search.GlobalSearchDomain
import kotlin.reflect.KType
import kotlin.reflect.typeOf

internal actual val searchRouteTypeMap: Map<KType, NavType<*>> =
    mapOf(typeOf<GlobalSearchDomain>() to object : NavType<GlobalSearchDomain>(isNullableAllowed = false) {
        override val name = "GlobalSearchDomain"

        override fun put(bundle: SavedState, key: String, value: GlobalSearchDomain) {
            NavType.StringType.put(bundle, key, value.name)
        }

        override fun get(bundle: SavedState, key: String): GlobalSearchDomain? =
            NavType.StringType[bundle, key]?.let(::parseValue)

        override fun parseValue(value: String): GlobalSearchDomain = GlobalSearchDomain.valueOf(value)

        override fun serializeAsValue(value: GlobalSearchDomain): String = value.name
    })
