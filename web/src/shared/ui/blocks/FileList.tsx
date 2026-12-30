import { localNumber } from "../../lib/money/money.ts";
import { useEffect, useState, type ReactNode } from "react";
import type { FileView } from "../../../api/types/transactions/FileView";
import { isLocal } from "../../lib/edition.ts";
import { readKeelFile } from "../../lib/keelFiles.ts";
import { asDataUrl } from "../../lib/device/photos.ts";
import { tr } from "../../language/tr.ts";

/** One of Keel, or one that is only here, with its content. */
export type Shown = FileView & { blob?: Blob };

const sizeOf = (bytes: number) => (bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${localNumber(bytes / 1024 / 1024, 1, 1)} MB`);

/** The photos and documents of something, to open them. `action` is what can be done with each one. */
export function FileList({ files, action }: { files: Shown[]; action?: (f: Shown) => ReactNode }) {
  if (!files.length) return null;
  return (
    <ul className="files">
      {files.map((f) => (
        <li key={f.id}>
          {f.blob ? (
            <span className="file">
              <Preview file={f} />
              <Name file={f} />
            </span>
          ) : (
            <a className="file" href={`/api/files/${f.id}`} target="_blank" rel="noopener">
              <Preview file={f} />
              <Name file={f} />
            </a>
          )}
          {action?.(f)}
        </li>
      ))}
    </ul>
  );
}

const Name = ({ file: f }: { file: Shown }) => (
  <span className="file-name">
    {f.name} <span className="muted">{sizeOf(f.size)}</span>
  </span>
);

function Preview({ file: f }: { file: Shown }) {
  const isImage = ["image/jpeg", "image/png", "image/webp"].includes(f.mime);
  const [url, setUrl] = useState(f.blob || isLocal ? "" : `/api/files/${f.id}`);
  useEffect(() => {
    if (!isImage || !(f.blob || isLocal)) return;
    const content = f.blob ? Promise.resolve(f.blob) : readKeelFile(f.id);
    void content.then(asDataUrl).then(setUrl, () => {});
  }, [f.id, f.blob, isImage]);
  if (isImage && url) return <img src={url} alt="" loading="lazy" onError={() => setUrl("")} />;
  return <span className="file-kind">{/\.(\w{1,4})$/.exec(f.name)?.[1]?.toUpperCase() ?? tr("Archivo")}</span>;
}
