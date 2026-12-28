import { notify } from "../../../shared/lib/toasts.ts";
import { useRegion } from "../../../shared/lib/region.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { useRegionOptions, useSaveRegion } from "../facades/region.ts";
import { RegionForm } from "../ui/RegionForm.tsx";

/** Whoever has not said where they are starts from what fits their device. */
export function RegionSettings() {
  const { chosen, region } = useRegion();
  const options = useRegionOptions();
  const save = useSaveRegion();
  if (options.isPending) return <Loading />;
  if (options.isError) return <Failure error={options.error} onRetry={() => void options.refetch()} />;
  return (
    <RegionForm
      region={chosen ? region : options.data.proposal}
      options={options.data}
      pending={save.isPending}
      error={save.error}
      // All that is on screen is painted again with it, this form too: `mutate` would not say anything.
      onSubmit={(r) => void save.mutateAsync(r).then(() => notify("País y moneda guardados"), () => {})}
    />
  );
}
