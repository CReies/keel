/** What the edition without a server needs before anything is painted. */
import { openHere, onChanged, send } from "../infrastructure/local/keel.ts";
import { checkDevice, startDevices } from "../infrastructure/local/devices.ts";
import { openLinks } from "../infrastructure/local/links.ts";
import { queryClient } from "../infrastructure/query/client.ts";
import { readFilesWith } from "../shared/lib/keelFiles.ts";

export function startLocal() {
  openHere();
  openLinks();
  readFilesWith(async (id) => (await send(`/api/files/${id}`)).blob());
  const refresh = () => void queryClient.invalidateQueries();
  onChanged(() => {
    refresh();
    void checkDevice();
  });
  void startDevices(refresh);
}
