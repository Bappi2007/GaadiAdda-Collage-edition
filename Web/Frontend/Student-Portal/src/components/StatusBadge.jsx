const MAP = {
  ACTIVE: { cls: "badge-success", icon: "✓", label: "ACTIVE" },
  UNLOCKED: { cls: "badge-success", icon: "🔓", label: "UNLOCKED" },
  CLOSED: { cls: "badge-neutral", icon: "●", label: "CLOSED" },
  OPEN: { cls: "badge-warning", icon: "●", label: "OPEN (ON CAMPUS)" },
  PENDING_VERIFICATION: { cls: "badge-warning", icon: "!", label: "PENDING VERIFICATION" },
  SCHEDULED: { cls: "badge-neutral", icon: "◷", label: "SCHEDULED" },
  LOCKED: { cls: "badge-error", icon: "🔒", label: "LOCKED" },
  SUSPENDED: { cls: "badge-error", icon: "✕", label: "SUSPENDED" },
  REVOKED: { cls: "badge-error", icon: "✕", label: "REVOKED" },
  EXPIRED: { cls: "badge-neutral", icon: "◷", label: "EXPIRED" },
};

export function StatusBadge({ status }) {
  const entry = MAP[status] ?? { cls: "badge-neutral", icon: "●", label: status || "UNKNOWN" };
  return (
    <span className={`badge ${entry.cls}`}>
      <span aria-hidden="true">{entry.icon}</span>
      {entry.label}
    </span>
  );
}
