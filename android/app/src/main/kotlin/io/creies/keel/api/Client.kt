package io.creies.keel.api

import io.creies.keel.bank.Memory
import io.creies.keel.bank.MemoryChange
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

@OptIn(ExperimentalSerializationApi::class)
val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}

private val JSON_TYPE = "application/json".toMediaType()
private const val COOKIE = "keel_session"
private const val USER = "X-Keel-User"

/** What can be said to the assistant besides text. A recording may explain the photos. */
data class Attached(val photos: List<File> = emptyList(), val voice: File? = null, val seconds: Int? = null) {
    val isEmpty get() = photos.isEmpty() && voice == null
}

/** Where Keel is and the key to get in. */
interface Credentials {
    val address: String?
    val token: String?
    /** Whose data the phone shows and sends. If the session were of someone else, Keel does nothing. */
    val user: String?
}

/** What Keel answers to who gets in. */
class Access(val address: String, val token: String, val person: Person)

/** Beyond this it is taken as out of reach. */
private const val PATIENCE = 8L
/** A photo over a slow network. */
private const val UPLOAD = 90L

/** Everything the app asks Keel. Failures are always an [ApiError]. */
class Client(private val credentials: Credentials, private val onAnswer: (reached: Boolean) -> Unit = {}) : TransactionsApi, SchedulesApi, FilesApi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .callTimeout(PATIENCE, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()
    private val patient by lazy {
        http.newBuilder().callTimeout(UPLOAD, TimeUnit.SECONDS).writeTimeout(UPLOAD, TimeUnit.SECONDS).build()
    }

    private class Reply(val body: String, val token: String?)

    private suspend fun send(method: String, path: String, body: RequestBody? = null, address: String? = credentials.address, client: OkHttpClient = http): Reply {
        val base = address ?: throw ApiError(ErrorDetail("no_session"))
        val request = Request.Builder().url("$base/api$path").method(method, body ?: EMPTY.takeIf { method != "GET" && method != "DELETE" })
        val call = client.newCall(request.signed().build())
        return suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (waiting.isCancelled) return
                    onAnswer(false)
                    waiting.resumeWithException(outOfReach(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use(::read) }
                    if (waiting.isCancelled) return
                    onAnswer((result.exceptionOrNull() as? ApiError)?.code !in listOf(OFFLINE, CERTIFICATE))
                    waiting.resumeWith(result)
                }
            })
        }
    }

    private fun Request.Builder.signed() = apply {
        credentials.token?.let { header("Cookie", "$COOKIE=$it") }
        credentials.user?.let { header(USER, it) }
    }

    private fun read(r: Response): Reply {
        val isJson = r.header("Content-Type")?.contains("json") == true
        // Something else answered: a proxy with Keel stopped, or the login page of a public network.
        if (!isJson && (r.code < 400 || r.code >= 502)) throw outOfReach()
        val body = try {
            r.body.string()
        } catch (e: IOException) {
            throw outOfReach(e)
        }
        if (!r.isSuccessful) {
            throw ApiError(runCatching { json.decodeFromString<ErrorDetail>(body) }.getOrElse { ErrorDetail("internal") })
        }
        val cookie = r.headers("Set-Cookie").firstOrNull { it.startsWith("$COOKIE=") }
        return Reply(body, cookie?.substringAfter('=')?.substringBefore(';'))
    }

    private fun outOfReach(e: IOException? = null) =
        if (e is SSLException) ApiError(CERTIFICATE, "La conexión no es segura: el celular no confía en el certificado de esa dirección. Si es de una autoridad tuya, instala su certificado raíz.")
        else ApiError(OFFLINE, "No hay conexión con Keel. Revisa tu red e intenta de nuevo.")

    private fun <T> decode(type: KSerializer<T>, body: String): T = try {
        json.decodeFromString(type, body)
    } catch (_: SerializationException) {
        throw ApiError("mismatch", "Keel respondió algo que esta versión de la app no entiende. Actualiza la app o el servidor.")
    }

    suspend fun <T> get(type: KSerializer<T>, path: String): T = decode(type, send("GET", path).body)

    private suspend fun <T> write(type: KSerializer<T>, method: String, path: String, body: JsonElement? = null): T =
        decode(type, send(method, path, body?.toString()?.toRequestBody(JSON_TYPE)).body)

    private suspend fun <T, D> write(type: KSerializer<T>, method: String, path: String, sent: KSerializer<D>, d: D): T =
        write(type, method, path, json.encodeToJsonElement(sent, d))

    private fun <D> fieldsOf(type: KSerializer<D>, d: D, vararg more: Pair<String, JsonElement>) =
        JsonObject((json.encodeToJsonElement(type, d) as JsonObject) + more)

    // Session.

    suspend fun session(address: String? = credentials.address): SessionStatus =
        decode(SessionStatus.serializer(), send("GET", "/session", address = address).body)

    suspend fun login(address: String, name: String, password: String, device: String): Access {
        if (!session(address).configured) throw ApiError("password_not_set", "Ese Keel es nuevo. Ábrelo primero en el navegador para crear tu contraseña.")
        return enter(address, "/session", device) {
            put("name", name)
            put("password", password)
        }
    }

    /** The first time of who was invited, or of who forgot the password and was given another code. */
    suspend fun setUp(address: String, code: String, password: String, device: String): Access = enter(address, "/setup", device) {
        put("code", code)
        put("password", password)
    }

    private suspend fun enter(address: String, path: String, device: String, fields: JsonObjectBuilder.() -> Unit): Access {
        val body = buildJsonObject {
            fields()
            put("device", device)
        }
        val reply = send("POST", path, body.toString().toRequestBody(JSON_TYPE), address)
        val token = reply.token ?: throw ApiError(ErrorDetail("internal"))
        // A server from when there was a single user ignores the name: it would let anyone in as the owner.
        val person = decode(SessionStatus.serializer(), reply.body).user ?: throw ApiError("old_server", "Ese Keel tiene una versión anterior a la app. Actualiza primero el servidor.")
        return Access(address, token, person)
    }

    suspend fun logout() {
        send("DELETE", "/session")
    }

    // Who is in, and the others.

    suspend fun rename(name: String) = write(Person.serializer(), "PUT", "/me", buildJsonObject { put("name", name) })

    /** Closes the other sessions. */
    suspend fun changePassword(current: String, password: String) = write(
        ListSerializer(Device.serializer()), "PUT", "/me/password",
        buildJsonObject {
            put("current", current)
            put("password", password)
        },
    )

    suspend fun sessions() = get(ListSerializer(Device.serializer()), "/sessions")

    suspend fun closeSession(id: String) = write(ListSerializer(Device.serializer()), "DELETE", "/sessions/$id")

    suspend fun users() = get(ListSerializer(User.serializer()), "/users")

    suspend fun invite(name: String) = write(Invitation.serializer(), "POST", "/users", buildJsonObject { put("name", name) })

    /** Whoever had a password stops getting in with it. */
    suspend fun renewCode(user: String) = write(Invitation.serializer(), "POST", "/users/$user/code")

    suspend fun setActive(user: String, active: Boolean) = write(ListSerializer(User.serializer()), "PUT", "/users/$user", buildJsonObject { put("active", active) })

    // Transactions.

    override suspend fun create(d: TransactionInput) =
        write(Transaction.serializer(), "POST", "/transactions", json.encodeToJsonElement(TransactionInput.serializer(), d))

    override suspend fun find(id: String) = get(Transaction.serializer(), "/transactions/$id")

    override suspend fun replace(d: TransactionInput, version: Long): Transaction {
        val data = json.encodeToJsonElement(TransactionInput.serializer(), d) as JsonObject
        return write(Transaction.serializer(), "PUT", "/transactions/${d.id}", JsonObject(data + ("version" to JsonPrimitive(version))))
    }

    override suspend fun delete(id: String, version: Long) {
        val body = buildJsonObject {
            putJsonArray("transactions") {
                addJsonObject {
                    put("id", id)
                    put("version", version)
                }
            }
            putJsonObject("change") { put("action", "delete") }
        }
        write(BatchResult.serializer(), "POST", "/transactions/batch", body)
    }

    suspend fun restore(id: String) {
        val body = buildJsonObject { putJsonArray("ids") { add(JsonPrimitive(id)) } }
        write(BatchResult.serializer(), "POST", "/transactions/restore", body)
    }

    suspend fun transactions(filter: Filter, before: String? = null, limit: Int = 50): TransactionPage {
        val url = urlOf(filter)
        before?.let { url.addQueryParameter("before", it) }
        url.addQueryParameter("limit", limit.toString())
        return get(TransactionPage.serializer(), "/transactions?${url.build().encodedQuery}")
    }

    /** Whether they were seen in the bank, in one of their accounts. */
    suspend fun verify(account: String, list: List<Transaction>, verified: Boolean) {
        val body = buildJsonObject {
            putJsonArray("transactions") {
                list.forEach { m ->
                    addJsonObject {
                        put("id", m.id)
                        put("version", m.version)
                    }
                }
            }
            putJsonObject("change") {
                put("action", "verify")
                put("account_id", account)
                put("verified", verified)
            }
        }
        write(BatchResult.serializer(), "POST", "/transactions/batch", body)
    }

    override suspend fun attach(transaction: String, id: String, name: String, content: File): Transaction {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("id", id)
            .addFormDataPart("file", name, content.asRequestBody("application/octet-stream".toMediaType()))
        return decode(Transaction.serializer(), send("POST", "/transactions/$transaction/files", form.build(), client = patient).body)
    }

    override suspend fun detach(transaction: String, id: String) = write(Transaction.serializer(), "DELETE", "/transactions/$transaction/files/$id")

    // Accounts.

    suspend fun addAccount(d: NewAccount) = write(Account.serializer(), "POST", "/accounts", NewAccount.serializer(), d)

    suspend fun changeAccount(a: Account, name: String, kind: AccountKind, chargesGmf: Boolean, archived: Boolean) = write(
        Account.serializer(), "PUT", "/accounts/${a.id}",
        buildJsonObject {
            put("version", a.version)
            put("name", name)
            put("kind", json.encodeToJsonElement(AccountKind.serializer(), kind))
            put("charges_gmf", chargesGmf)
            put("archived", archived)
        },
    )

    suspend fun reconcile(account: String, date: String, balance: Long?) =
        get(Reconciliation.serializer(), "/accounts/$account/reconciliation?date=$date${balance?.let { "&balance=$it" }.orEmpty()}")

    suspend fun close(account: String, date: String, balance: Long) = write(
        Account.serializer(), "POST", "/accounts/$account/closings",
        buildJsonObject {
            put("date", date)
            put("balance", balance)
        },
    )

    suspend fun reopenClosing(account: String, date: String) = write(Account.serializer(), "DELETE", "/accounts/$account/closings/$date")

    suspend fun rates(date: String) = get(ListSerializer(ExchangeRate.serializer()), "/rates?date=$date")

    suspend fun setRate(currency: Currency, date: String, rate: String) = write(
        ListSerializer(ExchangeRate.serializer()), "PUT", "/rates",
        buildJsonObject {
            put("currency", currency.name)
            put("date", date)
            put("rate", rate)
        },
    )

    // Cards.

    suspend fun cards() = get(ListSerializer(CardSummary.serializer()), "/cards")

    suspend fun card(id: String) = get(CardView.serializer(), "/cards/$id")

    suspend fun configure(id: String, d: CardSettings) =
        write(CardView.serializer(), "PUT", "/cards/$id", json.encodeToJsonElement(CardSettings.serializer(), d))

    /** Records the interest and the fees that a cutoff charged. */
    suspend fun recordCosts(id: String, cutoff: String) = write(CardView.serializer(), "POST", "/cards/$id/statements/$cutoff/costs")

    suspend fun typeStatement(id: String, cutoff: String, d: StatementInput) =
        write(CardView.serializer(), "PUT", "/cards/$id/statements/$cutoff", StatementInput.serializer(), d)

    suspend fun forgetStatement(id: String, cutoff: String) = write(CardView.serializer(), "DELETE", "/cards/$id/statements/$cutoff")

    suspend fun simulate(id: String, amount: Long, date: String, target: String?) =
        get(Simulation.serializer(), "/cards/$id/simulation?amount=$amount&date=$date${target?.let { "&target=$it" }.orEmpty()}")

    // Schedules.

    suspend fun calendar(from: String, to: String) = get(Calendar.serializer(), "/calendar?from=$from&to=$to")

    suspend fun schedules() = get(ScheduleList.serializer(), "/schedules")

    override suspend fun schedule(id: String) = get(ScheduleDetail.serializer(), "/schedules/$id")

    /** Repeating it with the same identifier does not add another. */
    suspend fun schedule(id: String, d: ScheduleData, amount: Long) =
        write(ScheduleDetail.serializer(), "POST", "/schedules", fieldsOf(ScheduleData.serializer(), d, "id" to JsonPrimitive(id), "amount" to JsonPrimitive(amount)))

    suspend fun reschedule(id: String, d: ScheduleData, version: Long) =
        write(ScheduleDetail.serializer(), "PUT", "/schedules/$id", fieldsOf(ScheduleData.serializer(), d, "version" to JsonPrimitive(version)))

    suspend fun changePrice(s: Schedule, amount: Long, from: String) = write(
        ScheduleDetail.serializer(), "PUT", "/schedules/${s.id}/price",
        buildJsonObject {
            put("amount", amount)
            put("from", from)
            put("version", s.version)
        },
    )

    suspend fun changeStatus(s: Schedule, status: ScheduleStatus) = write(
        ScheduleDetail.serializer(), "PUT", "/schedules/${s.id}/status",
        buildJsonObject {
            put("version", s.version)
            put("status", status.code)
        },
    )

    suspend fun deleteSchedule(s: Schedule) {
        send("DELETE", "/schedules/${s.id}?version=${s.version}")
    }

    override suspend fun answer(id: String, date: String, r: Resolution) =
        write(ScheduleDetail.serializer(), "PUT", "/schedules/$id/occurrences/$date", json.encodeToJsonElement(Resolution.serializer(), r))

    override suspend fun reopen(id: String, date: String) =
        decode(ScheduleDetail.serializer(), send("DELETE", "/schedules/$id/occurrences/$date").body)

    // Goals.

    suspend fun goals() = get(GoalList.serializer(), "/goals")

    /** Repeating it with the same identifier does not add another. */
    suspend fun addGoal(id: String, currency: Currency, d: GoalData) =
        write(Goal.serializer(), "POST", "/goals", fieldsOf(GoalData.serializer(), d, "id" to JsonPrimitive(id), "currency" to JsonPrimitive(currency.name)))

    suspend fun changeGoal(g: Goal, d: GoalData) =
        write(Goal.serializer(), "PUT", "/goals/${g.id}", fieldsOf(GoalData.serializer(), d, "version" to JsonPrimitive(g.version)))

    suspend fun deleteGoal(g: Goal) {
        send("DELETE", "/goals/${g.id}?version=${g.version}")
    }

    suspend fun shareGoal(g: Goal, shares: List<GoalShare>) = write(
        Goal.serializer(), "PUT", "/goals/${g.id}/shares",
        buildJsonObject {
            put("version", g.version)
            put("shares", json.encodeToJsonElement(ListSerializer(GoalShare.serializer()), shares))
        },
    )

    /** A purchase has its own date. */
    suspend fun closeGoal(id: String, date: String, purchase: Purchase?) = write(
        Goal.serializer(), "PUT", "/goals/$id/closing",
        buildJsonObject {
            put("date", date)
            put("purchase", purchase?.let { json.encodeToJsonElement(Purchase.serializer(), it) } ?: JsonNull)
        },
    )

    suspend fun reopenGoal(id: String) = write(Goal.serializer(), "DELETE", "/goals/$id/closing")

    // Budgets.

    suspend fun budgets(month: String) = get(BudgetMonth.serializer(), "/budgets?month=$month")

    suspend fun budget(d: BudgetInput) = write(BudgetMonth.serializer(), "PUT", "/budgets", BudgetInput.serializer(), d)

    // Loans.

    suspend fun loans() = get(ListSerializer(Loan.serializer()), "/loans")

    suspend fun addLoan(d: NewLoan) = write(Loan.serializer(), "POST", "/loans", NewLoan.serializer(), d)

    suspend fun changeLoan(id: String, d: LoanEdit) = write(Loan.serializer(), "PUT", "/loans/$id", LoanEdit.serializer(), d)

    suspend fun deleteLoan(l: Loan) {
        send("DELETE", "/loans/${l.id}?version=${l.version}")
    }

    suspend fun payLoan(id: String, d: LoanPayment) = write(Loan.serializer(), "POST", "/loans/$id/payments", LoanPayment.serializer(), d)

    suspend fun forgetPayment(loan: String, transaction: String) = write(Loan.serializer(), "DELETE", "/loans/$loan/payments/$transaction")

    /** How much of a payment already recorded was interest. Zero takes it away. */
    suspend fun setInterest(loan: String, transaction: String, interest: Long, id: String) = write(
        Loan.serializer(), "PUT", "/loans/$loan/payments/$transaction/interest",
        buildJsonObject {
            put("interest", interest)
            put("interest_id", id)
        },
    )

    // Investments.

    suspend fun investments() = get(Portfolio.serializer(), "/investments")

    /** Asks the public sources again. Whether all of them answered. */
    suspend fun refreshPrices() = decode(Boolean.serializer(), send("POST", "/prices/refresh", client = patient).body)

    private fun named(name: String, terms: CdtTerms, vararg more: Pair<String, JsonElement>) = JsonObject(
        mapOf("name" to JsonPrimitive(name), "terms" to json.encodeToJsonElement(CdtTerms.serializer(), terms)) + more,
    )

    suspend fun addCdt(id: String, holder: Holder, name: String, terms: CdtTerms, funding: Funding?) = write(
        Cdt.serializer(), "POST", "/cdts",
        named(
            name, terms, "id" to JsonPrimitive(id), "place" to json.encodeToJsonElement(Holder.serializer(), holder),
            "funding" to (funding?.let { json.encodeToJsonElement(Funding.serializer(), it) } ?: JsonNull),
        ),
    )

    suspend fun changeCdt(c: Cdt, name: String, terms: CdtTerms) = write(Cdt.serializer(), "PUT", "/cdts/${c.id}", named(name, terms, "version" to JsonPrimitive(c.version)))

    /** The new one, with what the previous one gave. */
    suspend fun renewCdt(c: Cdt, id: String, date: String, amount: Long, name: String, terms: CdtTerms) =
        write(Cdt.serializer(), "POST", "/cdts/${c.id}/renewal", named(name, terms, "id" to JsonPrimitive(id), "date" to JsonPrimitive(date), "amount" to JsonPrimitive(amount)))

    suspend fun deleteCdt(c: Cdt) {
        send("DELETE", "/cdts/${c.id}?version=${c.version}")
    }

    /** The interest of a date or, without one, the end. */
    suspend fun receive(cdt: String, payment: String?, d: CdtReceipt) = write(Cdt.serializer(), "PUT", receiptPath(cdt, payment), CdtReceipt.serializer(), d)

    suspend fun forgetReceipt(cdt: String, payment: String?) = write(Cdt.serializer(), "DELETE", receiptPath(cdt, payment))

    private fun receiptPath(cdt: String, payment: String?) = "/cdts/$cdt/${if (payment == null) "closing" else "payments/$payment"}"

    suspend fun asset(id: String) = get(AssetDetail.serializer(), "/assets/$id")

    private fun about(name: String, kind: AssetKind, fund: String?, vararg more: Pair<String, JsonElement>) = JsonObject(
        mapOf("name" to JsonPrimitive(name), "kind" to json.encodeToJsonElement(AssetKind.serializer(), kind), "fund_code" to JsonPrimitive(fund)) + more,
    )

    suspend fun addAsset(id: String, holder: Holder, name: String, kind: AssetKind, fund: String?) =
        write(AssetDetail.serializer(), "POST", "/assets", about(name, kind, fund, "id" to JsonPrimitive(id), "place" to json.encodeToJsonElement(Holder.serializer(), holder)))

    suspend fun changeAsset(a: Asset, name: String, kind: AssetKind, fund: String?) =
        write(AssetDetail.serializer(), "PUT", "/assets/${a.id}", about(name, kind, fund, "version" to JsonPrimitive(a.version)))

    suspend fun deleteAsset(a: Asset) {
        send("DELETE", "/assets/${a.id}?version=${a.version}")
    }

    suspend fun operate(asset: String, o: Operation) = write(AssetDetail.serializer(), "PUT", "/assets/$asset/operations", Operation.serializer(), o)

    suspend fun deleteOperation(asset: String, id: String, version: Long) = write(AssetDetail.serializer(), "DELETE", "/assets/$asset/operations/$id?version=$version")

    suspend fun setPrice(asset: String, date: String, price: String) = write(
        AssetDetail.serializer(), "PUT", "/assets/$asset/prices",
        buildJsonObject {
            put("date", date)
            put("price", price)
        },
    )

    suspend fun deletePrice(asset: String, date: String) = write(AssetDetail.serializer(), "DELETE", "/assets/$asset/prices/$date")

    suspend fun funds(text: String) = get(ListSerializer(Fund.serializer()), "/funds?${"http://keel/".toHttpUrl().newBuilder().addQueryParameter("text", text).build().encodedQuery}")

    // The panel.

    suspend fun summary(from: String, to: String) = get(Summary.serializer(), "/summary?from=$from&to=$to&compare=previous")

    suspend fun trends() = get(ListSerializer(CurrencyTrend.serializer()), "/trends")

    /** What was explained about the banks, with what was learned on the phone. */
    suspend fun memory(change: MemoryChange) =
        if (change.isEmpty) get(Memory.serializer(), "/concepts")
        else write(Memory.serializer(), "PUT", "/concepts", json.encodeToJsonElement(MemoryChange.serializer(), change))

    /** How the person wants Keel to look, with what changed on the phone. */
    suspend fun look(changes: List<LookPieceChange>) =
        (if (changes.isEmpty()) get(LookPieces.serializer(), "/look") else write(LookPieces.serializer(), "PUT", "/look", LookChange.serializer(), LookChange(changes))).pieces

    // The assistant.

    suspend fun assistant() = get(AssistantStatus.serializer(), "/assistant")

    suspend fun setUpAssistant(d: AssistantInput) = write(AssistantStatus.serializer(), "PUT", "/assistant", AssistantInput.serializer(), d)

    suspend fun discord() = get(DiscordStatus.serializer(), "/discord")

    /** The server asks Discord whether it is good. */
    suspend fun connectDiscord(token: String) = decode(
        DiscordStatus.serializer(), send("PUT", "/discord", buildJsonObject { put("token", token) }.toString().toRequestBody(JSON_TYPE), client = patient).body,
    )

    suspend fun discordCode() = write(DiscordStatus.serializer(), "POST", "/discord/code")

    suspend fun unlinkDiscord() = write(DiscordStatus.serializer(), "DELETE", "/discord/link")

    suspend fun disconnectDiscord() = write(DiscordStatus.serializer(), "DELETE", "/discord")

    // Imports.

    suspend fun imports() = get(ListSerializer(ImportRecord.serializer()), "/imports")

    /** Files are long, and Keel makes a copy before. */
    private suspend fun <T, D> bring(type: KSerializer<T>, path: String, sent: KSerializer<D>, d: D): T =
        decode(type, send("POST", path, json.encodeToString(sent, d).toRequestBody(JSON_TYPE), client = patient).body)

    suspend fun undoImport(id: String) = decode(Undone.serializer(), send("POST", "/imports/$id/undo", client = patient).body)

    suspend fun parseStatements(texts: List<StatementText>) = bring(ParsedStatements.serializer(), "/imports/statements", ListSerializer(StatementText.serializer()), texts)

    suspend fun previewReading(d: Readings) = bring(ListSerializer(ReadingResult.serializer()), "/imports/reading/preview", Readings.serializer(), d)

    suspend fun confirmReading(d: Readings) = bring(ListSerializer(ReadingResult.serializer()), "/imports/reading", Readings.serializer(), d)

    /** Without options, the saved template is used, or they are inferred. */
    suspend fun parseCsv(text: String, options: CsvOptions?) = bring(
        ParsedCsv.serializer(), "/imports/csv", JsonObject.serializer(),
        buildJsonObject {
            put("text", text)
            put("options", options?.let { json.encodeToJsonElement(CsvOptions.serializer(), it) } ?: JsonNull)
        },
    )

    /** What it answers is of no use here. */
    suspend fun saveTemplate(name: String, headers: List<String>, options: CsvOptions) {
        val path = "http://keel/".toHttpUrl().newBuilder().addPathSegment(name).build().encodedPath
        val body = buildJsonObject {
            put("headers", json.encodeToJsonElement(ListSerializer(String.serializer()), headers))
            put("options", json.encodeToJsonElement(CsvOptions.serializer(), options))
        }
        send("PUT", "/csv-templates$path", body.toString().toRequestBody(JSON_TYPE))
    }

    suspend fun previewCategories(text: String) =
        bring(ListSerializer(FoundCategory.serializer()), "/imports/categories/preview", JsonObject.serializer(), buildJsonObject { put("text", text) })

    suspend fun saveCategories(d: List<ChosenCategory>) = bring(SavedCategories.serializer(), "/imports/categories", ListSerializer(ChosenCategory.serializer()), d)

    /** The history of Actual. Without confirming, only what would happen. */
    suspend fun actual(file: ByteArray, options: ActualOptions, confirm: Boolean): ActualImport {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "actual.zip", file.toRequestBody("application/zip".toMediaType()))
            .addFormDataPart("options", json.encodeToString(ActualOptions.serializer(), options))
        return decode(ActualImport.serializer(), send("POST", "/imports/actual${if (confirm) "" else "/preview"}", form.build(), client = patient).body)
    }

    // Categories and copies.

    suspend fun addCategory(name: String, kind: CategoryKind, parent: String?) = write(
        Category.serializer(), "POST", "/categories",
        buildJsonObject {
            put("name", name)
            put("kind", json.encodeToJsonElement(CategoryKind.serializer(), kind))
            put("parent_id", parent)
        },
    )

    suspend fun changeCategory(id: String, name: String, archived: Boolean, parent: String?) = write(
        Category.serializer(), "PUT", "/categories/$id",
        buildJsonObject {
            put("name", name)
            put("archived", archived)
            putJsonObject("place") { put("parent_id", parent) }
        },
    )

    suspend fun backups() = get(ListSerializer(BackupFile.serializer()), "/backups")

    suspend fun backUp() = decode(ListSerializer(BackupFile.serializer()), send("POST", "/backups", client = patient).body)

    suspend fun startOver() {
        // A backup can take time. Never repeat the removal after a connection failure.
        send("POST", "/start-over", client = patient.newBuilder().retryOnConnectionFailure(false).build())
    }

    /** Brings a file as it is, without holding it in memory. */
    suspend fun download(path: String, to: () -> OutputStream): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${credentials.address}/api$path")
        try {
            patient.newCall(request.signed().build()).execute().use { r ->
                if (!r.isSuccessful) read(r)
                if (r.header("Content-Disposition") == null) throw outOfReach()
                to().use { r.body.byteStream().copyTo(it) }
            }
        } catch (e: IOException) {
            throw outOfReach(e)
        }
    }

    suspend fun unlockAssistant() = write(AssistantStatus.serializer(), "POST", "/assistant/unlock")

    suspend fun conversations() = get(ListSerializer(ConversationSummary.serializer()), "/conversations")

    suspend fun conversation(id: String) = get(Conversation.serializer(), "/conversations/$id")

    suspend fun deleteConversation(id: String) {
        send("DELETE", "/conversations/$id")
    }

    /** Sends a message, or the same one again. Keel answers at once and the reply is read afterwards. */
    suspend fun say(conversation: String, id: String, text: String, files: Attached): Conversation {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("id", id)
            .addFormDataPart("text", text)
        files.photos.forEach { form.addFormDataPart("photo", "photo.jpg", it.asRequestBody("image/jpeg".toMediaType())) }
        files.voice?.let { form.addFormDataPart("voice", "voice.ogg", it.asRequestBody("audio/ogg".toMediaType())) }
        files.seconds?.let { form.addFormDataPart("seconds", it.toString()) }
        return decode(Conversation.serializer(), send("POST", "/conversations/$conversation/messages", form.build(), client = patient).body)
    }

    /** With `edited`, what the user corrected before confirming. */
    suspend fun confirm(proposal: String, edited: TransactionInput? = null) =
        write(Transaction.serializer(), "POST", "/proposals/$proposal/confirm", edited?.let { json.encodeToJsonElement(TransactionInput.serializer(), it) })

    suspend fun cancel(proposal: String) {
        send("POST", "/proposals/$proposal/cancel")
    }

    suspend fun undo(proposal: String) {
        send("POST", "/proposals/$proposal/undo")
    }

    private companion object {
        val EMPTY = ByteArray(0).toRequestBody()
    }
}

private val PRIVATE_HOST = Regex("""localhost|127\..+|10\..+|192\.168\..+|172\.(1[6-9]|2\d|3[01])\..+|.+\.local""")

sealed interface Address {
    data class Valid(val url: String) : Address
    data class Wrong(val why: String) : Address
}

/** The address typed on the first use. Without encryption, only inside a private network. */
fun readAddress(text: String): Address {
    val typed = text.trim().trimEnd('/')
    val url: HttpUrl = (if ("://" in typed) typed else "https://$typed").toHttpUrlOrNull()
        ?: return Address.Wrong("Escribe la dirección con la que abres Keel, como keel.example.com.")
    if (!url.isHttps && !PRIVATE_HOST.matches(url.host)) {
        return Address.Wrong("Sin https, la contraseña viajaría sin cifrar. Solo se permite dentro de tu red local.")
    }
    return Address.Valid(url.newBuilder().encodedPath("/").query(null).fragment(null).username("").password("").build().toString().trimEnd('/'))
}

private fun urlOf(filter: Filter) = "http://keel/".toHttpUrl().newBuilder().apply { filter.query().forEach { (k, v) -> addQueryParameter(k, v) } }

/** The CSV with what matches a filter. */
fun exportPath(filter: Filter): String = "/transactions/export" + urlOf(filter).build().encodedQuery?.let { "?$it" }.orEmpty()
