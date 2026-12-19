const MAP = {
  ACTIVE: { cls: "badge-success", icon: "✓", label: "ACTIVE" },
  ACCEPTED: { cls: "badge-success", icon: "✓", label: "ACCEPTED" },
  UNLOCKED: { cls: "badge-success", icon: "🔓", label: "UNLOCKED" },
  CLOSED: { cls: "badge-neutral", icon: "●", label: "CLOSED" },
  OPEN: { cls: "badge-warning", icon: "●", label: "OPEN" },
  PENDING: { cls: "badge-warning", icon: "!", label: "PENDING" },
  PENDING_VERIFICATION: { cls: "badge-warning", icon: "!", label: "PENDING VERIFICATION" },
  CONFLICT: { cls: "badge-error", icon: "⚠", label: "CONFLICT" },
  LOCKED: { cls: "badge-error", icon: "🔒", label: "LOCKED" },
  SUSPENDED: { cls: "badge-error", icon: "✕", label: "SUSPENDED" },
  REVOKED: { cls: "badge-error", icon: "✕", label: "REVOKED" },
  REJECTED: { cls: "badge-error", icon: "✕", label: "REJECTED" },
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
