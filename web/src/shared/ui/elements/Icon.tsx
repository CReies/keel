/** All of them are drawn with the same line, on a grid of 24. */
export const Icon = ({ d, size = 24 }: { d: string; size?: number }) => (
  <svg className="icon" viewBox="0 0 24 24" width={size} height={size} fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d={d} />
  </svg>
);

export const USER = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM4.5 20.5c.7-3.5 3.7-5.5 7.5-5.5s6.8 2 7.5 5.5";
export const USERS = "M9 11.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7ZM2.5 19.5c.5-3 3-4.8 6.5-4.8s6 1.8 6.5 4.8M15.5 4.8a3.5 3.5 0 0 1 0 6.4M18 15.2c1.9.7 3.1 2.2 3.5 4.3";
export const ADD_USER = "M10 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM3 20.5c.6-3.5 3.3-5.5 7-5.5 1.3 0 2.5.2 3.5.7M18.5 14.5v6M15.5 17.5h6";
export const CONTRAST = "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17ZM12 3.5v17M12 8h5.5M12 12h8.5M12 16h7.5";
export const TAG = "M3.5 4.5v6.7l9.3 9.3 7.7-7.7-9.3-9.3H4.5a1 1 0 0 0-1 1ZM8 8.5h.01";
export const CHAT = "M4.5 5h15a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H11l-4.5 3.5V17h-2a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1ZM8 9.5h8M8 12.7h5";
export const DISKS = "M12 3.5c4.4 0 7.5 1.2 7.5 2.7S16.4 9 12 9 4.5 7.7 4.5 6.2 7.6 3.5 12 3.5ZM4.5 6.2v11.6c0 1.5 3.1 2.7 7.5 2.7s7.5-1.2 7.5-2.7V6.2M4.5 12c0 1.5 3.1 2.7 7.5 2.7s7.5-1.2 7.5-2.7";
export const PLUG = "M9 3.5v5M15 3.5v5M6.5 8.5h11v3a5.5 5.5 0 0 1-11 0ZM12 17v3.5";
export const BANK = "M12 3.5 3.5 8.5h17ZM5.5 11.5v6M10 11.5v6M14 11.5v6M18.5 11.5v6M3.5 20.5h17";
export const CROSS = "m6 6 12 12M18 6 6 18";
export const EYE = "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12ZM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z";
export const SERVER = "M4.5 4.5h15v6h-15ZM4.5 13.5h15v6h-15ZM8 7.5h.01M8 16.5h.01M12 7.5h4M12 16.5h4";
export const HEART = "M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.29 1.5 4.04 3 5.5l7 7Z";
export const PREVIOUS = "M14.5 5.5 8 12l6.5 6.5";
export const NEXT = "m9.5 5.5 6.5 6.5-6.5 6.5";
export const PHONE = "M8 2.5h8A1.5 1.5 0 0 1 17.5 4v16a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 20V4A1.5 1.5 0 0 1 8 2.5ZM11 18.5h2";
export const BROWSER = "M4.5 5h15a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1ZM3.5 9.5h17M7 7.3h.01M10 7.3h.01";
export const COPY = "M9.5 8.5h10v12h-10ZM14.5 8.5v-5h-10v12h5";
export const SHARE = "M12 15V3.5M7.5 8 12 3.5 16.5 8M5.5 12.5v8h13v-8";
export const PENCIL = "m5 19 .8-4L16.4 4.4a1.6 1.6 0 0 1 2.3 0l.9.9a1.6 1.6 0 0 1 0 2.3L9 18.2ZM14.5 6.3l3.2 3.2";
