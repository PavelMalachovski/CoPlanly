package com.coparently.app.domain.billing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [EntitlementRule] against `functions/test/fixtures/entitlement-cases.json`, the file the server's
 * `functions/billing.js` is tested against too, so the phone and the server never disagree about
 * whether a family may create and change. Found from `shared/`, Gradle's working directory for a
 * JVM test.
 */
class EntitlementFixtureTest {

    private val fixture: JsonObject = run {
        val file = File("../functions/test/fixtures/entitlement-cases.json")
        assertTrue(file.isFile, "the shared fixture is missing: ${file.absolutePath}")
        Json.parseToJsonElement(file.readText()).jsonObject
    }

    @Test
    fun fixtureIsWideEnough() {
        assertTrue(cases().size >= 16)
    }

    @Test
    fun everyCaseMatchesTheFixture() {
        for (case in cases()) {
            val name = case.getValue("name").jsonPrimitive.content
            val paired = case.getValue("paired").jsonPrimitive.boolean
            val now = case.getValue("nowMillis").jsonPrimitive.long
            val expected = case.getValue("state").jsonPrimitive.content
            val billing = case["billing"]?.takeUnless { it is JsonNull }?.jsonObject?.let(::billingOf)

            val actual = EntitlementRule.evaluate(billing, paired, now)
            assertEquals(expected, wireName(actual), name)
            assertEquals(expected != "locked", actual.open, "$name: open")
        }
    }

    private fun billingOf(json: JsonObject): FamilyBilling = FamilyBilling(
        members = listOf("a", "b"),
        trialEndsAtMillis = json.getValue("trialEndsAtMillis").jsonPrimitive.long,
        comped = json.getValue("comped").jsonPrimitive.boolean,
        subscription = json["subscription"]?.takeUnless { it is JsonNull }?.jsonObject?.let {
            FamilySubscription(
                plan = "monthly",
                state = SubscriptionState.fromWire(it.getValue("state").jsonPrimitive.contentOrNull),
                expiresAtMillis = it.getValue("expiresAtMillis").jsonPrimitive.long,
                autoRenewing = true,
                purchaserUid = "a"
            )
        },
        otherActiveSubscriptions = 0
    )

    private fun wireName(entitlement: Entitlement): String = when (entitlement) {
        Entitlement.Solo -> "solo"
        Entitlement.Unknown -> "unknown"
        Entitlement.Comped -> "comped"
        is Entitlement.Subscribed -> "subscribed"
        is Entitlement.Trial -> "trial"
        is Entitlement.Locked -> "locked"
    }

    private fun cases(): List<JsonObject> =
        fixture.getValue("cases").jsonArray.map { it.jsonObject }
}
