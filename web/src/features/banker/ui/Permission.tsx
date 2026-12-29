import { listed } from "../../../shared/language/listed.ts";
import { tr } from "../../../shared/language/tr.ts";

type Props = {
  /** Where it goes. Empty: nowhere. */
  to: string[];
  onlyVoice: boolean;
  accepted: boolean;
  error: string | undefined;
  onAccept: (value: boolean) => void;
};

/** What leaves this Keel, and the permission for it. */
export function Permission({ to, onlyVoice, accepted, error, onAccept }: Props) {
  return (
    <div className="field">
      {to.length === 0 ? (
        <p>{tr("Nada sale de tu red: lo que le escribas, las fotos y las cifras que consulte van solo a ese modelo.")}</p>
      ) : (
        <label className="check">
          <input type="checkbox" checked={accepted} onChange={(e) => onAccept(e.target.checked)} {...(error && { "aria-invalid": true, "aria-describedby": "e-accepted" })} />
          <span>
            {onlyVoice
              ? tr("Acepto que las notas de voz salgan de Keel hacia {places}.", { places: listed(to) })
              : tr("Acepto que lo que le escriba, las fotos, las notas de voz y las cifras que consulte salgan de Keel hacia {places}.", { places: listed(to) })}
          </span>
        </label>
      )}
      {error && (
        <p id="e-accepted" className="error">
          {error}
        </p>
      )}
      <p className="help">{tr("Keel guarda las fotos en la conversación y en el movimiento que confirmes, y borra los audios apenas los lee. Oculta los números de tarjeta que escribas, pero en una foto no puede ocultarlos.")}</p>
    </div>
  );
}
