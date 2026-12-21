package com.example

import com.example.data.local.Product
import com.example.data.local.User
import com.example.data.local.UserLicenseRecord
import com.example.data.remote.CatalogoError
import com.example.data.remote.CatalogoLogic
import com.example.data.remote.FirestoreMappers
import com.example.data.remote.ProductoCatalogo
import com.example.ui.navigation.ModulePermissions
import com.example.ui.navigation.Screen
import com.example.utils.CurrencyMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartListModuleTest {

    @Test
    fun licenseDefaultsTreatNullAsDisabled() {
        val rec = UserLicenseRecord(googleAccount = "tienda@gmail.com", status = "ACTIVE")
        assertFalse(rec.resolvedCatalogEnabled())
        assertEquals("SmartList286", rec.resolvedCatalogLabel())
        assertEquals("ADMIN,SUPERVISOR", rec.resolvedCatalogRoles())
    }

    @Test
    fun modulePermissionsGateSmartListByLicenseAndRole() {
        val admin = User(id = 1, username = "admin", pin = "1234", role = "ADMIN")
        val cashier = User(id = 2, username = "caja", pin = "1111", role = "CASHIER")
        val supervisor = User(id = 3, username = "sup", pin = "2222", role = "SUPERVISOR")

        // Disabled -> hidden for everyone including ADMIN
        assertFalse(Screen.SmartList.route in ModulePermissions.resolveAllowedRoutes(admin, catalogEnabled = false, isLicensed = true))
        // Unlicensed -> hidden even if catalogEnabled = true
        assertFalse(Screen.SmartList.route in ModulePermissions.resolveAllowedRoutes(admin, catalogEnabled = true, isLicensed = false))
        // Enabled + ADMIN,SUPERVISOR -> allowed for admin & supervisor, denied for cashier
        assertTrue(Screen.SmartList.route in ModulePermissions.resolveAllowedRoutes(admin, catalogEnabled = true, catalogRoles = "ADMIN,SUPERVISOR", isLicensed = true))
        assertTrue(Screen.SmartList.route in ModulePermissions.resolveAllowedRoutes(supervisor, catalogEnabled = true, catalogRoles = "ADMIN,SUPERVISOR", isLicensed = true))
        assertFalse(Screen.SmartList.route in ModulePermissions.resolveAllowedRoutes(cashier, catalogEnabled = true, catalogRoles = "ADMIN,SUPERVISOR", isLicensed = true))
        // Enabled + CASHIER in CSV -> allowed for cashier
        assertTrue(Screen.SmartList.route in ModulePermissions.resolveAllowedRoutes(cashier, catalogEnabled = true, catalogRoles = "ADMIN,SUPERVISOR,CASHIER", isLicensed = true))
    }

    @Test
    fun slugAndStoragePathsFollowContract() {
        val slug = CatalogoLogic.generateSlug("Bodega La Esquina — Ñañá!", "ab12")
        assertEquals("bodega-la-esquina-nana-ab12", slug)

        val path = CatalogoLogic.buildPhotoPath("uid-123", "A001/test", 1766300000L)
        assertEquals("uid-123/p-A001_test-1766300000.jpg", path)

        val url = "https://rpldrdopicbyunuulgnh.supabase.co/storage/v1/object/public/catalogo/uid-123/p-A001-1766300000.jpg?v=1"
        assertEquals("uid-123/p-A001-1766300000.jpg", CatalogoLogic.extractStoragePathFromPublicUrl(url, "uid-123"))
        assertNull(CatalogoLogic.extractStoragePathFromPublicUrl(url, "other-uid"))
        assertEquals(1766300000L, CatalogoLogic.extractPhotoEpochSecondsFromUrl(url))
    }

    @Test
    fun buildSyncPlanGroupsSixOperationsAndSkipsRecipesAndCombos() {
        val pNew = Product(id = 1, code = "A001", name = "Harina PAN", category = "Víveres", priceUsd = 1.50, stock = 12.5)
        val pRemove = Product(id = 2, code = "A002", name = "Arroz", category = "Víveres", priceUsd = 2.00, stock = 5.0)
        val pRestore = Product(id = 3, code = "A003", name = "Azúcar", category = "Víveres", priceUsd = 1.80, stock = 3.0)
        val pPriceAndStock = Product(id = 4, code = "A004", name = "Aceite", category = "Víveres", priceUsd = 4.25, stock = 7.125)
        val pRecipe = Product(id = 5, code = "R001", name = "Receta", category = "Cocina", priceUsd = 5.00, stock = 0.0, isRecipe = true)
        val pCombo = Product(id = 6, code = "C001", name = "Combo", category = "Ofertas", priceUsd = 9.00, stock = 0.0, isCombo = true)

        val remote = listOf(
            ProductoCatalogo(id = "r2", negocioId = "n1", nombre = "Arroz", precio = 2.00, existencias = 5.0, publicado = true, origenId = FirestoreMappers.canonicalProductDocId(pRemove)),
            ProductoCatalogo(id = "r3", negocioId = "n1", nombre = "Azúcar", precio = 1.80, existencias = 3.0, publicado = false, origenId = FirestoreMappers.canonicalProductDocId(pRestore)),
            ProductoCatalogo(id = "r4", negocioId = "n1", nombre = "Aceite", precio = 4.00, existencias = 7.120, publicado = true, origenId = FirestoreMappers.canonicalProductDocId(pPriceAndStock))
        )

        val draft = mapOf(
            FirestoreMappers.canonicalProductDocId(pNew) to true,
            FirestoreMappers.canonicalProductDocId(pRemove) to false,
            FirestoreMappers.canonicalProductDocId(pRestore) to true,
            FirestoreMappers.canonicalProductDocId(pRecipe) to true,
            FirestoreMappers.canonicalProductDocId(pCombo) to true
        )
        val pendingPhotos = mapOf(
            FirestoreMappers.canonicalProductDocId(pPriceAndStock) to "https://example.com/new.jpg"
        )

        val plan = CatalogoLogic.buildSyncPlan(
            products = listOf(pNew, pRemove, pRestore, pPriceAndStock, pRecipe, pCombo),
            remoteProducts = remote,
            draft = draft,
            pendingPhotos = pendingPhotos
        )

        assertEquals(listOf("A001"), plan.subir.map { it.origenId })
        assertEquals(listOf("A002"), plan.quitar.map { it.origenId })
        assertEquals(listOf("A003"), plan.volver.map { it.origenId })
        assertEquals(listOf("A004"), plan.precio.map { it.origenId })
        assertEquals(listOf("A004"), plan.existencias.map { it.origenId })
        assertEquals(listOf("A004"), plan.foto.map { it.origenId })
    }

    @Test
    fun pricesAndStocksComparisonRoundsCorrectly() {
        assertFalse(CatalogoLogic.pricesDiffer(10.004, 10.001))
        assertTrue(CatalogoLogic.pricesDiffer(10.00, 10.01))
        assertFalse(CatalogoLogic.stocksDiffer(5.1234, 5.1231))
        assertTrue(CatalogoLogic.stocksDiffer(5.123, 5.124))
        assertTrue(CatalogoLogic.stocksDiffer(null, 5.0))
        assertEquals(365.0, CurrencyMath.convertUsdToBs(10.0, 36.5), 0.001)
        assertEquals(500.0, CurrencyMath.convertUsdToBs(10.0, 50.0), 0.001)
    }

    @Test
    fun firestoreIndexEnforces400EntryCapAndOmitsUrls() {
        val items = listOf(
            ProductoCatalogo(
                id = "1",
                negocioId = "n1",
                nombre = "Harina PAN",
                precio = 1.5,
                fotoUrl = "https://x.supabase.co/storage/v1/object/public/catalogo/u1/p-A001-1766300000.jpg",
                publicado = true,
                orden = 1,
                origenId = "A001"
            )
        )
        val pubMap = CatalogoLogic.buildCatalogStatePubMap(items)
        assertNotNull(pubMap)
        assertEquals(mapOf("p" to true, "f" to 1766300000L, "s" to 1), pubMap!!["A001"])

        val overLimit = (1..401).map {
            ProductoCatalogo(id = "$it", negocioId = "n1", nombre = "P$it", orden = it, origenId = "P$it")
        }
        assertNull(CatalogoLogic.buildCatalogStatePubMap(overLimit))
    }

    @Test
    fun errorTranslationHandlesRlsAuthOfflineAndMissingColumn() {
        assertEquals(CatalogoError.NotOwnerRls, CatalogoLogic.translateError("ERROR: 42501 new row violates row-level security policy"))
        assertEquals(CatalogoError.SessionExpired, CatalogoLogic.translateError("401 JWT expired"))
        assertEquals(CatalogoError.MissingExistenciasColumn, CatalogoLogic.translateError("ERROR: 42703 column productos.existencias does not exist"))
        assertEquals(CatalogoError.Offline, CatalogoLogic.translateError("Unable to resolve host rpldrdopicbyunuulgnh.supabase.co"))
    }
}
