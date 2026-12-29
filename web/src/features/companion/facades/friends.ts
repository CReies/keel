import { useMutation, useQuery } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { ApiError, errorText } from "../../../shared/lib/errors.ts";
import type { Mode } from "../../appearance/model/themes.ts";
import { friendOf, FRIENDS, isOwn, type Friend } from "../model/friends.ts";
import { addRim } from "../model/rim.ts";
import * as api from "../services/companions.ts";

/** Those that the person brought. */
export function useOwnFriends(wanted = true): Friend[] {
  const { data } = useQuery({ ...saved(["companions"], api.listCompanions), enabled: wanted });
  return useMemo(() => data?.map(friendOf) ?? [], [data]);
}

/** Nothing is asked for one of Keel. */
export function useFriend(id: string | undefined): Friend | undefined {
  const own = useOwnFriends(Boolean(id && isOwn(id)));
  return id === undefined ? undefined : [...FRIENDS, ...own].find((f) => f.id === id);
}

const urlOf = (picture: string) => `data:image/png;base64,${picture}`;

async function open(url: string) {
  const image = new Image();
  image.src = url;
  await image.decode();
  return image;
}

async function rimmed(url: string): Promise<string> {
  const image = await open(url);
  const canvas = document.createElement("canvas");
  [canvas.width, canvas.height] = [image.naturalWidth, image.naturalHeight];
  const context = canvas.getContext("2d")!;
  context.drawImage(image, 0, 0);
  const drawn = context.getImageData(0, 0, canvas.width, canvas.height);
  addRim(drawn.data, canvas.width);
  context.putImageData(drawn, 0, 0);
  return canvas.toDataURL();
}

/** Its picture for the page as it is now. Until the edge is drawn, it is seen without it. */
export function useOwnPicture(friend: Friend | undefined, mode: Mode): string | undefined {
  const url = friend?.own && urlOf(friend.own.picture);
  const [dark, setDark] = useState<{ of: string; url: string }>();
  useEffect(() => {
    if (!url || mode !== "dark") return;
    let gone = false;
    rimmed(url).then((edged) => !gone && setDark({ of: url, url: edged }), () => {});
    return () => void (gone = true);
  }, [url, mode]);
  return mode === "dark" && dark?.of === url ? dark?.url : url;
}

/** Keel reads its card. Only here it is known whether its picture can be drawn. */
async function preview(file: File) {
  const seen = await api.previewCompanion(file);
  await open(urlOf(seen.companion.picture)).catch(() => {
    throw new ApiError("plugin_damaged", errorText({ code: "plugin_damaged" }));
  });
  return seen;
}
export const usePreviewFriend = () => useMutation({ mutationFn: preview });
export const useAddFriend = () => useWrite(api.addCompanion);
export const useRemoveFriend = () => useWrite(api.removeCompanion);
