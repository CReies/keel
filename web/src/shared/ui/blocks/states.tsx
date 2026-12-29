import { messageOf } from "../../lib/errors.ts";
import { Link } from "../elements/Link.tsx";
import { ScreenTitle } from "../elements/ScreenTitle.tsx";
import { tr } from "../../language/tr.ts";

/** `title`, in these three, is the name of the page when nothing else says it. */
export const Loading = ({ title }: { title?: string }) => (
  <>
    <ScreenTitle>{title}</ScreenTitle>
    <output className="loading">{tr("Cargando…")}</output>
  </>
);

export const Failure = ({ title, error, onRetry }: { title?: string; error: unknown; onRetry: () => void }) => (
  <>
    <ScreenTitle>{title}</ScreenTitle>
    <div className="empty" role="alert">
      <p>{messageOf(error)}</p>
      <button type="button" className="button" onClick={onRetry}>
        {tr("Reintentar")}
      </button>
    </div>
  </>
);

/** The address is of something that is not there. */
export const Missing = ({ title, text, href, back }: { title: string; text: string; href: string; back: string }) => (
  <>
    <ScreenTitle>{title}</ScreenTitle>
    <div className="empty">
      <p>{text}</p>
      <Link className="button" href={href}>
        {back}
      </Link>
    </div>
  </>
);
