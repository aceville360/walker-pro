package com.walkerpro.app.data

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*

/** Play Billing for the Walker pro Plus subscription. */
object Billing {
    const val PRODUCT = "walker_plus_monthly"

    fun purchase(activity: Activity, onResult: (String?) -> Unit) {
        val client = BillingClient.newBuilder(activity)
            .setListener { _, _ -> }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()

        fun finish(msg: String?) { runCatching { client.endConnection() }; onResult(msg) }

        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) return finish("Billing unavailable (${result.responseCode})")
                val query = QueryProductDetailsParams.newBuilder()
                    .setProductList(listOf(
                        QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(PRODUCT)
                            .setProductType(BillingClient.ProductType.SUBS)
                            .build()
                    )).build()
                client.queryProductDetailsAsync(query) { res, list ->
                    val details = list?.firstOrNull()
                    if (res.responseCode != BillingClient.BillingResponseCode.OK || details == null)
                        return@queryProductDetailsAsync finish("Product not configured in Play Console")
                    val params = BillingFlowParams.newBuilder()
                        .setProductDetailsParamsList(listOf(
                            BillingFlowParams.ProductDetailsParams.newBuilder()
                                .setProductDetails(details)
                                .build()
                        )).build()
                    val launch = client.launchBillingFlow(activity, params)
                    finish(if (launch.responseCode == BillingClient.BillingResponseCode.OK) null else "Launch failed (${launch.responseCode})")
                }
            }

            override fun onBillingServiceDisconnected() = finish("Billing disconnected")
        })
    }
}
