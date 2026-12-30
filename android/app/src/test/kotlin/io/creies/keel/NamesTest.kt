package io.creies.keel

import io.creies.keel.core.network.json
import io.creies.keel.look.domain.LookEntry
import io.creies.keel.look.domain.LookPiece
import io.creies.keel.look.domain.LookState
import io.creies.keel.look.domain.WidgetStyle
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.domain.Candidate
import io.creies.keel.session.ThemeChoice
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Split
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import java.io.File
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import org.junit.Assert.assertEquals
import org.junit.Test

/** What an installed app left written in the phone. With another name, an update would not find it. */
class NamesTest {
    private val code = File("src/main/kotlin").walk().filter { it.extension == "kt" }.map { it.readText() }.joinToString("\n")

    private fun written(pattern: String) = Regex(pattern).findAll(code).map { it.groupValues[1] }.toSortedSet().joinToString(" ")

    private fun <T> assertKept(text: String, type: KSerializer<T>, data: T) {
        assertEquals(text, json.encodeToString(type, data))
        assertEquals(data, json.decodeFromString(type, text))
    }

    /** The widget on the home screen, the permission to read notifications, what was already notified and the work that waits. */
    @Test
    fun whatAndroidRemembersKeepsItsName() {
        for (name in listOf("KeelApp", "MainActivity", "Widget", "SendWorker", "bank.Listener", "bank.Undo", "schedules.RemindWorker")) {
            Class.forName("io.creies.keel.$name", false, javaClass.classLoader)
        }
    }

    @Test
    @OptIn(ExperimentalSerializationApi::class)
    fun theOpenScreensKeepTheirName() {
        val names = """
            Accounts AccountPage EditAccount Reconcile Categories EditCategory Backups WidgetStyles
            EditLook Import SetUpBanker Discord Telegram Licenses Statement Movements Panel CategoryPage
            Banker Settings SettingsPage ChangePassword Users UserPage Invite Notices
            Banks EditBank Learned Record Cards Installments CardPage Configure Schedules SchedulePage Confirm
            NewPrice EditSchedule Calendar Goals GoalPage EditGoal ShareGoal CloseGoal
            Budgets EditBudget Loans LoanPage EditLoan PayLoan LoanInterest Investments
            InvestmentPage CdtPage EditCdt ReceiveCdt AssetPage EditAsset Operate WritePrice
            WriteRate CorrectCash EditRegion
        """.trim().split(Regex("\\s+"))
        val screens = Place.serializer().descriptor.getElementDescriptor(1)
        assertEquals(names.map { "io.creies.keel.Place.$it" }.sorted(), (0 until screens.elementsCount).map(screens::getElementName).sorted())
    }

    @Test
    fun theOutboxIsReadByTheNextVersion() {
        assertKept(
            """{"id":"m","date":"2027-01-05","kind":"expense","account_id":"a","to_account_id":null,"amount":1500,"to_amount":null,"category_id":null,"description":"Café","note":"","tags":["x"],"charges_gmf":true,"splits":[{"category_id":"c","amount":1500}],"to_date":null,"card":null}""",
            TransactionInput.serializer(),
            TransactionInput("m", "2027-01-05", TransactionKind.Expense, "a", amount = 1500, description = "Café", tags = listOf("x"), chargesGmf = true, splits = listOf(Split("c", 1500))),
        )
        assertKept(
            """{"schedule":"s","due":"2027-01-05","updatePrice":true,"others":["o"],"similar":{"transaction_id":"t","date":"2027-01-04","amount":100,"description":"Luz"}}""",
            Occurrence.serializer(), Occurrence("s", "2027-01-05", updatePrice = true, others = listOf("o"), similar = Candidate("t", "2027-01-04", 100, "Luz")),
        )
    }

    @Test
    fun theLookIsReadByTheNextVersion() = assertKept(
        """{"sync":true,"pieces":{"active":{"value":{"theme":"dots","name":null,"accent":null,"paper":null,"chart":null},"at":7,"pending":true}}}""",
        LookState.serializer(), LookState(pieces = mapOf("active" to LookEntry(LookPiece("dots"), 7, pending = true))),
    )

    @Test
    fun theKeysOfWhatIsKeptStay() {
        assertEquals("accounts asset between budgets card cards categories companions goals investments loans month recent schedule schedules soon suggestions summary trends", written("""Kept(?:Each)?\(store, "(\w+)""""))
        assertEquals("desk", written("""store\.(?:read|write)\("(\w+)""""))
        assertEquals("keel.db", written("""SQLiteOpenHelper\(context, "([\w.]+)", null, 4\)"""))
    }

    @Test
    fun thePreferencesOfThePhoneStay() {
        assertEquals("device", written("""getSharedPreferences\("(\w+)""""))
        assertEquals(
            "address admin banks companion companion_door effects effects_saver eggs eggs_skipped fingerprint hidden last lock name person pie pin pin_failures reads reads_since reminds theme token widget",
            written("""(?:get|put)(?:String|Boolean|Long|Int)\("(\w+)""""),
        )
        assertEquals("session", written("""const val NAME = "(\w+)""""))
        assertEquals("System Light Dark", ThemeChoice.entries.joinToString(" "))
        assertEquals("Keel Circles Phone Black", WidgetStyle.entries.joinToString(" "))
    }
}
