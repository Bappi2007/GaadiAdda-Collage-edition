function IconBase({ children, size = 18 }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      style={{ flexShrink: 0 }}
    >
      {children}
    </svg>
  );
}

export function IconOverview({ size }) {
  return (
    <IconBase size={size}>
      <rect x="3" y="3" width="7" height="7" rx="1.5" />
      <rect x="14" y="3" width="7" height="7" rx="1.5" />
      <rect x="3" y="14" width="7" height="7" rx="1.5" />
      <rect x="14" y="14" width="7" height="7" rx="1.5" />
    </IconBase>
  );
}

export function IconGateLog({ size }) {
  return (
    <IconBase size={size}>
      <path d="M4 7h11m0 0-3-3m3 3-3 3" />
      <path d="M20 17H9m0 0 3-3m-3 3 3 3" />
    </IconBase>
  );
}

export function IconEntry({ size }) {
  return (
    <IconBase size={size}>
      <path d="M12 5v14m0 0-5-5m5 5 5-5" />
    </IconBase>
  );
}

export function IconExit({ size }) {
  return (
    <IconBase size={size}>
      <path d="M12 19V5m0 0-5 5m5-5 5 5" />
    </IconBase>
  );
}

export function IconUsers({ size }) {
  return (
    <IconBase size={size}>
      <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
      <circle cx="9" cy="7" r="4" />
      <path d="M22 21v-2a4 4 0 0 0-3-3.87" />
      <path d="M16 3.13a4 4 0 0 1 0 7.75" />
    </IconBase>
  );
}

export function IconVehicle({ size }) {
  return (
    <IconBase size={size}>
      <path d="M5 17H3v-5l2-5h14l2 5v5h-2" />
      <circle cx="7.5" cy="17" r="2" />
      <circle cx="16.5" cy="17" r="2" />
      <path d="M9.5 17h5" />
    </IconBase>
  );
}

export function IconVisit({ size }) {
  return (
    <IconBase size={size}>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7v5l3 2" />
    </IconBase>
  );
}

export function IconGate({ size }) {
  return (
    <IconBase size={size}>
      <path d="M4 20V6a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v14" />
      <path d="M2 20h20" />
      <path d="M9 12h6" />
    </IconBase>
  );
}

export function IconStaff({ size }) {
  return (
    <IconBase size={size}>
      <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10Z" />
      <path d="m9 12 2 2 4-4" />
    </IconBase>
  );
}

export function IconOffline({ size }) {
  return (
    <IconBase size={size}>
      <path d="M2 2l20 20" />
      <path d="M8.5 16.5a5 5 0 0 1 7 0" />
      <path d="M5 12.8a10 10 0 0 1 5.2-2.7" />
      <path d="M19 12.8a10 10 0 0 0-2.6-1.8" />
    </IconBase>
  );
}

export function IconAudit({ size }) {
  return (
    <IconBase size={size}>
      <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8Z" />
      <path d="M14 2v6h6" />
      <path d="M8 13h8M8 17h5" />
    </IconBase>
  );
}

export function IconRefresh({ size }) {
  return (
    <IconBase size={size}>
      <path d="M21 12a9 9 0 1 1-2.64-6.36" />
      <path d="M21 3v6h-6" />
    </IconBase>
  );
}

export function IconLogout({ size }) {
  return (
    <IconBase size={size}>
      <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
      <path d="m16 17 5-5-5-5" />
      <path d="M21 12H9" />
    </IconBase>
  );
}

export function IconSearch({ size }) {
  return (
    <IconBase size={size}>
      <circle cx="11" cy="11" r="7" />
      <path d="m20 20-3.5-3.5" />
    </IconBase>
  );
}

export function IconDownload({ size }) {
  return (
    <IconBase size={size}>
      <path d="M12 3v12m0 0-4-4m4 4 4-4" />
      <path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2" />
    </IconBase>
  );
}

export function IconClose({ size }) {
  return (
    <IconBase size={size}>
      <path d="M18 6 6 18M6 6l12 12" />
    </IconBase>
  );
}

export function IconCheck({ size = 14 }) {
  return (
    <IconBase size={size}>
      <path d="m5 12 4.5 4.5L19 7" />
    </IconBase>
  );
}

export function IconAlert({ size = 14 }) {
  return (
    <IconBase size={size}>
      <path d="M12 9v4m0 4h.01" />
      <path d="M10.3 3.9 2.4 18a2 2 0 0 0 1.7 3h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z" />
    </IconBase>
  );
}

export function IconLock({ size = 14 }) {
  return (
    <IconBase size={size}>
      <rect x="5" y="11" width="14" height="10" rx="2" />
      <path d="M8 11V7a4 4 0 0 1 8 0v4" />
    </IconBase>
  );
}

export function IconUnlock({ size = 14 }) {
  return (
    <IconBase size={size}>
      <rect x="5" y="11" width="14" height="10" rx="2" />
      <path d="M8 11V7a4 4 0 0 1 7.6-1.7" />
    </IconBase>
  );
}
