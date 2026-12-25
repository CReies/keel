import { messageOf } from "../../lib/errors.ts";

export function Failure({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <div className="empty" role="alert">
      <p>{messageOf(error)}</p>
      <button type="button" className="button" onClick={onRetry}>
        Reintentar
      </button>
    </div>
  );
}

export const Loading = () => (
  <p className="loading" role="status">
    Cargando…
  </p>
);
