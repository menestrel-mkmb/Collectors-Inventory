package com.collector.inventory.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = StartRoute) {
        composable<StartRoute> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Collector Inventory") }
        }
        composable<TypesRoute> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Tipos") }
        }
        composable<CatalogRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<CatalogRoute>()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Catálogo #${route.typeId}") }
        }
        composable<TypeEditorRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<TypeEditorRoute>()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Editor #${route.typeId}") }
        }
        composable<ItemFormNewRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ItemFormNewRoute>()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Novo item #${route.typeId}") }
        }
        composable<ItemFormEditRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ItemFormEditRoute>()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Editar item #${route.itemId}") }
        }
    }
}
