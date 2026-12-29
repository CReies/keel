import { useEffect, useRef, useState } from "react";
import { tr } from "../../../shared/language/tr.ts";

const LONGEST = 5 * 60;
const TYPES = ["audio/webm;codecs=opus", "audio/mp4", "audio/ogg;codecs=opus"];

export const canRecord = () => Boolean(navigator.mediaDevices?.getUserMedia) && typeof MediaRecorder !== "undefined";

interface Session {
  recorder: MediaRecorder;
  start: number;
  send: boolean;
}

/** Records the microphone. It lets go of it as soon as the recording ends, however it ends. */
export function useRecorder(onReady: (voice: Blob, seconds: number) => void, onError: (text: string) => void) {
  const [seconds, setSeconds] = useState<number | null>(null);
  const session = useRef<Session | null>(null);
  const ready = useRef(onReady);
  useEffect(() => {
    ready.current = onReady;
  });

  function stop(send: boolean) {
    const s = session.current;
    if (!s) return;
    s.send = send;
    session.current = null;
    setSeconds(null);
    if (s.recorder.state !== "inactive") s.recorder.stop();
  }

  async function start() {
    if (!canRecord()) return onError(tr("Para grabar, abre Keel por su dirección segura (https)."));
    let stream: MediaStream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    } catch {
      return onError(tr("Keel no tiene permiso para usar el micrófono. Actívalo en los permisos del navegador."));
    }
    const mimeType = TYPES.find((t) => MediaRecorder.isTypeSupported(t));
    const recorder = new MediaRecorder(stream, { ...(mimeType && { mimeType }), audioBitsPerSecond: 32_000 });
    const s: Session = { recorder, start: Date.now(), send: false };
    const parts: Blob[] = [];
    recorder.ondataavailable = (e) => parts.push(e.data);
    recorder.onstop = () => {
      stream.getTracks().forEach((t) => t.stop());
      const lasted = Math.max(1, Math.round((Date.now() - s.start) / 1000));
      if (s.send && parts.length) ready.current(new Blob(parts, { type: recorder.mimeType }), lasted);
    };
    recorder.start();
    session.current = s;
    setSeconds(0);
  }

  const recording = seconds !== null;
  useEffect(() => {
    if (!recording) return;
    const timer = setInterval(() => {
      const s = session.current;
      if (!s) return;
      const n = Math.floor((Date.now() - s.start) / 1000);
      setSeconds(n);
      if (n >= LONGEST) stop(true);
    }, 250);
    return () => clearInterval(timer);
  }, [recording]);
  useEffect(() => () => stop(false), []);

  return { seconds, start: () => void start(), stop };
}
