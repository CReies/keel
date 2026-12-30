import { Celebration } from "../features/plans/containers/Celebration.tsx";
import { InstallmentsPage } from "../features/installments/containers/InstallmentsPage.tsx";
import { lazy, Suspense, useEffect } from "react";
import { Brand } from "./Brand.tsx";
import { AccountDetail } from "../features/accounts/containers/AccountDetail.tsx";
import { Accounts } from "../features/accounts/containers/Accounts.tsx";
import { Around, Behind, Corner } from "../features/appearance/containers/around.tsx";
import { Banker } from "../features/banker/containers/Banker.tsx";
import { Bubble } from "../features/banker/containers/Bubble.tsx";
import { BankerLink } from "../features/companion/containers/BankerLink.tsx";
import { Company } from "../features/companion/containers/Company.tsx";
import { useBankerName } from "../features/companion/facades/company.ts";
import { Dashboard } from "../features/dashboard/containers/Dashboard.tsx";
import { Budgets } from "../features/budgets/containers/Budgets.tsx";
import { CardPage } from "../features/cards/containers/CardPage.tsx";
import { Cards } from "../features/cards/containers/Cards.tsx";
import { GoalPage } from "../features/goals/containers/GoalPage.tsx";
import { Goals } from "../features/goals/containers/Goals.tsx";
import { AssetPage } from "../features/investments/containers/asset/AssetPage.tsx";
import { CdtPage } from "../features/investments/containers/cdt/CdtPage.tsx";
import { Investments } from "../features/investments/containers/Investments.tsx";
import { LoanPage } from "../features/loans/containers/LoanPage.tsx";
import { Loans } from "../features/loans/containers/Loans.tsx";
import { CalendarPage } from "../features/schedules/containers/calendar/Calendar.tsx";
import { SchedulePage } from "../features/schedules/containers/schedule/SchedulePage.tsx";
import { Schedules } from "../features/schedules/containers/Schedules.tsx";
import { useLanguageSync } from "../features/language/facades/language.ts";
import { useRegionReady } from "../features/region/facades/region.ts";
import { useSession } from "../features/session/facades/session.ts";
import { ImportPage } from "../features/import/containers/ImportPage.tsx";
import { Login } from "../features/session/containers/Login.tsx";
import { ConnectionNotice } from "../features/transactions/containers/Pending.tsx";
import { Settings } from "../features/settings/containers/Settings.tsx";
import { setAmountVisibility, useAmountVisibility } from "../shared/lib/money/amounts.ts";
import { useRegion } from "../shared/lib/region.ts";
import { isLocal } from "../shared/lib/edition.ts";
import { useWide } from "../shared/lib/device/media.ts";
import { navigate, usePath } from "../shared/lib/route.ts";
import { Failure, Loading } from "../shared/ui/blocks/states.tsx";
import { Beside } from "../shared/ui/elements/BigFigure.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { RecordPanel } from "../features/transactions/containers/RecordPanel.tsx";
import { RecordProvider, useRecord } from "../features/transactions/containers/RecordSheet.tsx";
import { Transactions } from "../features/transactions/containers/Transactions.tsx";
import { tr } from "../shared/language/tr.ts";
import { rich } from "../shared/language/Rich.tsx";

const Elsewhere = __LOCAL__ ? lazy(() => import("../features/local/containers/Elsewhere.tsx")) : undefined;

/** What needs a server, for now. */
const ONLY_WITH_SERVER = ["/banker", "/asistente", "/plugins", "/usuarios", "/importar"];

const VIEWS = [
  { path: "/", name: tr("Panel"), View: Dashboard },
  { path: "/movimientos", name: tr("Movimientos"), View: Transactions },
  { path: "/cuentas", name: tr("Cuentas"), View: Accounts },
  { path: "/ajustes", name: tr("Ajustes"), View: Settings },
];

/** On the phone the bar is full: these are reached from the dashboard and the accounts. */
const CALENDAR = { path: "/calendario", name: tr("Calendario"), View: CalendarPage, parent: "/" };
const CARDS = { path: "/tarjetas", name: tr("Tarjetas"), View: Cards, parent: "/cuentas" };
const INVESTMENTS = { path: "/inversiones", name: tr("Inversiones"), View: Investments, parent: "/cuentas" };
const LOANS = { path: "/prestamos", name: tr("Préstamos"), View: Loans, parent: "/cuentas" };
const INSTALLMENTS = { path: "/cuotas", name: tr("Cuotas"), View: InstallmentsPage, parent: "/cuentas" };
const GOALS = { path: "/objetivos", name: tr("Objetivos"), View: Goals, parent: "/" };
const BANKER = { path: "/banker", name: tr("Banker"), View: Banker, parent: "/" };
const BUDGETS = { path: "/presupuestos", name: tr("Presupuestos"), View: Budgets, parent: "/" };

/** Screens that hang from one in the menu. */
const ALL_INNER_VIEWS = [
  { path: "/cuenta", name: tr("Cuenta"), View: AccountDetail, parent: "/cuentas" },
  // One screen, that does not start over when going from one section to another.
  { path: "/mi-cuenta", name: tr("Mi cuenta"), View: Settings, parent: "/ajustes" },
  { path: "/apariencia", name: tr("Apariencia"), View: Settings, parent: "/ajustes" },
  { path: "/finanzas", name: tr("Finanzas"), View: Settings, parent: "/ajustes" },
  { path: "/asistente", name: tr("Ajustes del Banker"), View: Settings, parent: "/ajustes" },
  { path: "/datos", name: tr("Datos"), View: Settings, parent: "/ajustes" },
  { path: "/plugins", name: tr("Plugins"), View: Settings, parent: "/ajustes" },
  { path: "/sistema", name: tr("Sistema"), View: Settings, parent: "/ajustes" },
  { path: "/pais", name: tr("País y moneda"), View: Settings, parent: "/finanzas" },
  { path: "/usuarios", name: tr("Usuarios"), View: Settings, parent: "/sistema" },
  { path: "/importar", name: tr("Importar"), View: ImportPage, parent: "/datos" },
  BANKER,
  CARDS,
  INVESTMENTS,
  { path: "/cdt", name: "CDT", View: CdtPage, parent: "/inversiones" },
  { path: "/activo", name: tr("Inversión"), View: AssetPage, parent: "/inversiones" },
  LOANS,
  { path: "/prestamo", name: tr("Préstamo"), View: LoanPage, parent: "/prestamos" },
  INSTALLMENTS,
  GOALS,
  { path: "/objetivo", name: tr("Objetivo"), View: GoalPage, parent: "/objetivos" },
  BUDGETS,
  CALENDAR,
  { path: "/programados", name: tr("Programados"), View: Schedules, parent: "/calendario" },
  { path: "/programado", name: tr("Programado"), View: SchedulePage, parent: "/calendario" },
  { path: "/tarjeta", name: tr("Tarjeta"), View: CardPage, parent: "/tarjetas" },
];
const INNER_VIEWS = isLocal ? ALL_INNER_VIEWS.filter((v) => !ONLY_WITH_SERVER.includes(v.path)) : ALL_INNER_VIEWS;

export function App() {
  return (
    <>
      <Behind />
      <Beside value={<Corner />}>
        {Elsewhere ? (
          <Suspense>
            <Elsewhere>
              <Inside />
            </Elsewhere>
          </Suspense>
        ) : (
          <Inside />
        )}
      </Beside>
    </>
  );
}

function Inside() {
  const s = useSession();
  if (s.isPending) return <Loading title={tr("Keel")} />;
  if (s.isError) return <Failure title={tr("Keel")} error={s.error} onRetry={() => void s.refetch()} />;
  if (!s.data.active) return <Login configured={s.data.configured} />;
  return <Painted />;
}

/** Every amount and every date is written as the region says: with another one, all is painted again. */
function Painted() {
  const { region } = useRegion();
  useLanguageSync();
  if (!useRegionReady()) return <Loading title={tr("Keel")} />;
  return (
    <RecordProvider key={JSON.stringify(region)}>
      <Shell />
    </RecordProvider>
  );
}

function Shell() {
  const path = usePath();
  const view = INNER_VIEWS.find((v) => v.path === path) ?? VIEWS.find((v) => v.path === path) ?? VIEWS[0]!;
  const hidden = useAmountVisibility() === "hidden";
  const banker = useBankerName().name;
  const nameOf = (v: { path: string; name: string }) => (v.path === BANKER.path ? banker : v.name);
  const title = nameOf(view);
  const wide = useWide();
  // The calendar goes right after the transactions.
  const menu = wide ? VIEWS.toSpliced(3, 0, CARDS, INVESTMENTS, LOANS, INSTALLMENTS, GOALS, BUDGETS).toSpliced(2, 0, CALENDAR).toSpliced(1, 0, ...(isLocal ? [] : [BANKER])) : VIEWS;
  let inMenu = view.path;
  while (!menu.some((v) => v.path === inMenu)) inMenu = INNER_VIEWS.find((v) => v.path === inMenu)?.parent ?? "/";
  const record = useRecord();

  useEffect(() => {
    document.title = view.path === "/" ? tr("Keel") : `${title}, Keel`;
  }, [view, title]);

  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      const typing = (e.target as HTMLElement).closest("input, select, textarea, dialog, [role=dialog]");
      if (typing || e.ctrlKey || e.metaKey || e.altKey) return;
      if (e.key === "n") {
        e.preventDefault();
        record();
      } else if (e.key === "/") {
        e.preventDefault();
        if (location.pathname !== "/movimientos") navigate("/movimientos");
        requestAnimationFrame(() => document.getElementById("search")?.focus());
      }
    }
    addEventListener("keydown", onKey);
    return () => removeEventListener("keydown", onKey);
  }, [record]);

  // The shortcut of the installed app.
  useEffect(() => {
    if (!new URLSearchParams(location.search).has("registrar")) return;
    navigate("/", { replace: true });
    record();
  }, [record]);

  const links = menu.map((v) => (
    <Link key={v.path} href={v.path} aria-current={v.path === inMenu ? (v.path === view.path ? "page" : "true") : undefined}>
      {nameOf(v)}
    </Link>
  ));
  const newButton = (
    <button type="button" className="button strong record" onClick={() => record()}>
      {rich("Registrar{value}", { value: wide && <kbd>N</kbd> })}
    </button>
  );
  const eye = (
    <button type="button" className="button quiet eye" aria-pressed={hidden} onClick={() => setAmountVisibility(hidden ? "visible" : "hidden")}>
      {hidden ? tr("Mostrar montos") : tr("Ocultar montos")}
    </button>
  );
  return (
    <div className="shell">
      <a className="skip" href="#content">
        {tr("Ir al contenido")}
      </a>
      {wide ? (
        <nav className="sidebar" aria-label={tr("Principal")}>
          <Brand />
          {newButton}
          {links}
          {eye}
        </nav>
      ) : (
        <nav className="bottom-bar" aria-label={tr("Principal")}>
          {links.slice(0, 2)}
          {newButton}
          {links.slice(2)}
        </nav>
      )}
      <main id="content" tabIndex={-1}>
        <div className="page">
          <ConnectionNotice />
          {!wide && view.path === "/" && (
            <div className="top-actions">
              <Brand />
              {eye}
              {!isLocal && (
                <BankerLink className="button" href="/banker">
                  {banker}
                </BankerLink>
              )}
            </div>
          )}
          <view.View />
        </div>
        <RecordPanel />
      </main>
      <Around />
      {!isLocal && wide && view.path !== BANKER.path && <Bubble />}
      {!isLocal && <Company path={view.path} />}
      <Celebration />
    </div>
  );
}
