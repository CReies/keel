/** How the content of a file of Keel is read when its address answers nobody. */
let read: ((id: string) => Promise<Blob>) | undefined;
export const readFilesWith = (f: (id: string) => Promise<Blob>) => void (read = f);
export const readKeelFile = (id: string) => read?.(id) ?? Promise.reject(new Error("There is a server"));
