package fr.al.negatif

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * Version Pro = achat unique Google Play (produit intégré "negatif_pro").
 *
 * Builds de test (debug, ex. l'APK GitHub) : Pro débloqué d'office, avec un réglage pour
 * simuler la version gratuite (l'achat réel décide alors, ce qui permet de tester l'achat avec
 * un compte testeur de licence). Builds publiés sur Google Play : Pro seulement après achat.
 */
class ProManager(
    private val activity: Activity,
    private val onChanged: () -> Unit,
) : PurchasesUpdatedListener {

    private val prefs = activity.getSharedPreferences("negatif", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    val isDebugBuild: Boolean = (activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /** Build de test uniquement : faire comme si Pro n'était pas acheté. */
    var simulateFree: Boolean = prefs.getBoolean(K_SIMULATE_FREE, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_SIMULATE_FREE, value).apply()
            onChanged()
        }

    /** Dernier état connu de l'achat (gardé pour fonctionner hors ligne). */
    private var purchased: Boolean = prefs.getBoolean(K_PRO, false)

    /** Build de test : Pro d'office, sauf en simulation (l'achat réel décide, pour le tester). */
    val isPro: Boolean get() = if (isDebugBuild && !simulateFree) true else purchased

    /** Prix affiché par Google Play (ex. "9,99 €"), null tant qu'il n'est pas connu. */
    var price: String? = null
        private set

    private var productDetails: ProductDetails? = null

    private val client: BillingClient = BillingClient.newBuilder(activity)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    fun start() {
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    refresh()
                    loadProduct()
                }
            }

            override fun onBillingServiceDisconnected() {
                // Reconnexion automatique (enableAutoServiceReconnection).
            }
        })
    }

    /** Relit les achats (au démarrage et à chaque retour dans l'appli). */
    fun refresh() {
        if (!client.isReady) return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handle(purchases, completeList = true)
            }
        }
    }

    private fun loadProduct() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()
        client.queryProductDetailsAsync(params) { billingResult, result ->
            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            val details = result.productDetailsList.firstOrNull() ?: return@queryProductDetailsAsync
            val offerPrice = details.oneTimePurchaseOfferDetailsList?.firstOrNull()?.formattedPrice
            main.post {
                productDetails = details
                price = offerPrice
                onChanged()
            }
        }
    }

    /** Lance l'achat ; false si impossible (appli pas installée depuis Google Play, hors ligne...). */
    fun buy(): Boolean {
        val details = productDetails ?: return false
        val offer = details.oneTimePurchaseOfferDetailsList?.firstOrNull()
        val builder = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
        if (offer != null) builder.setOfferToken(offer.offerToken)
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(builder.build()))
            .build()
        return client.launchBillingFlow(activity, flow).responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> if (purchases != null) handle(purchases, completeList = false)
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
            else -> Unit // annulé ou erreur : rien ne change
        }
    }

    /**
     * completeList = la liste complète des achats (queryPurchases) : elle fait foi, un achat
     * remboursé disparaît. Sinon (achat qui vient d'avoir lieu) on ne fait qu'ajouter.
     */
    @Suppress("DEPRECATION")
    private fun handle(purchases: List<Purchase>, completeList: Boolean) {
        var owned = false
        for (p in purchases) {
            if (!p.products.contains(PRODUCT_ID)) continue
            if (p.purchaseState == Purchase.PurchaseState.PURCHASED) {
                owned = true
                // Sans accusé de réception sous 3 jours, Google rembourse automatiquement.
                if (!p.isAcknowledged) {
                    val ack = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
                    client.acknowledgePurchase(ack) { }
                }
            }
        }
        main.post {
            if (owned || completeList) {
                purchased = owned
                prefs.edit().putBoolean(K_PRO, owned).apply()
            }
            onChanged()
        }
    }

    fun end() {
        client.endConnection()
    }

    companion object {
        /** Identifiant du produit intégré à créer dans la Play Console. */
        const val PRODUCT_ID = "negatif_pro"

        private const val K_PRO = "pro_purchased"
        private const val K_SIMULATE_FREE = "pro_simulate_free"
    }
}
