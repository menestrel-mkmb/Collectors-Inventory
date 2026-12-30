package com.collector.inventory.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.collector.inventory.AppContainer
import com.collector.inventory.ui.catalog.CatalogScreen
import com.collector.inventory.ui.editor.TypeEditorScreen
import com.collector.inventory.ui.itemform.ItemFormScreen
import com.collector.inventory.ui.types.TypesScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = StartRoute) {
        composable<StartRoute> {
            LaunchedEffect(Unit) {
                val last = container.lastTypeId()
                val types = withContext(Dispatchers.IO) {
                    runCatching { container.collectionTypeService.listTypeSummaries() }.getOrDefault(emptyList())
                }
                val target: Any = when {
                    last != null && types.any { it.type.id == last } -> CatalogRoute(last)
                    types.isNotEmpty() -> CatalogRoute(types.first().type.id).also {
                        container.setLastTypeId(types.first().type.id)
                    }
                    else -> TypesRoute
                }
                withContext(Dispatchers.Main) {
                    when (target) {
                        is CatalogRoute -> navController.navigate(target) {
                            popUpTo<StartRoute> { inclusive = true }
                            launchSingleTop = true
                        }
                        else -> navController.navigate(TypesRoute) {
                            popUpTo<StartRoute> { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Carregando…",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        composable<TypesRoute> {
            TypesScreen(container, navController)
        }
        composable<CatalogRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<CatalogRoute>()
            CatalogScreen(container, route.typeId, navController, backStackEntry.savedStateHandle)
        }
        composable<TypeEditorRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<TypeEditorRoute>()
            TypeEditorScreen(container, route.typeId, navController, backStackEntry.savedStateHandle)
        }
        composable<ItemFormNewRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ItemFormNewRoute>()
            ItemFormScreen(container, route.typeId, null, navController, backStackEntry.savedStateHandle)
        }
        composable<ItemFormEditRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ItemFormEditRoute>()
            ItemFormScreen(container, null, route.itemId, navController, backStackEntry.savedStateHandle)
        }
    }
}
