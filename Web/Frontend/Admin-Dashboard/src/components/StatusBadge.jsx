import { IconAlert, IconCheck, IconClose, IconEntry, IconExit, IconLock, IconUnlock, IconVisit } from "./Icons.jsx";

const MAP = {
  ACTIVE: { cls: "badge-success", Icon: IconCheck, label: "ACTIVE" },
  AUTHORIZED: { cls: "badge-success", Icon: IconCheck, label: "AUTHORIZED" },
  ACCEPTED: { cls: "badge-success", Icon: IconCheck, label: "ACCEPTED" },
  UNLOCKED: { cls: "badge-success", Icon: IconUnlock, label: "UNLOCKED" },
  CLOSED: { cls: "badge-neutral", Icon: IconCheck, label: "CLOSED" },
  ENTRY: { cls: "badge-navy", Icon: IconEntry, label: "ENTRY" },
  EXIT: { cls: "badge-accent", Icon: IconExit, label: "EXIT" },
  OPEN: { cls: "badge-warning", Icon: IconVisit, label: "OPEN" },
  PENDING: { cls: "badge-warning", Icon: IconAlert, label: "PENDING" },
  PROVISIONAL_ENTRY: { cls: "badge-warning", Icon: IconAlert, label: "PROVISIONAL" },
  PENDING_VERIFICATION: { cls: "badge-warning", Icon: IconAlert, label: "PENDING VERIFICATION" },
  CONFLICT: { cls: "badge-error", Icon: IconAlert, label: "CONFLICT" },
  DENIED: { cls: "badge-error", Icon: IconClose, label: "DENIED" },
  LOCKED: { cls: "badge-error", Icon: IconLock, label: "LOCKED" },
  SUSPENDED: { cls: "badge-error", Icon: IconClose, label: "SUSPENDED" },
  REVOKED: { cls: "badge-error", Icon: IconClose, label: "REVOKED" },
  REJECTED: { cls: "badge-error", Icon: IconClose, label: "REJECTED" },
  MANUAL_EXCEPTION: { cls: "badge-warning", Icon: IconAlert, label: "MANUAL EXCEPTION" },
  FACULTY: { cls: "badge-accent", Icon: IconCheck, label: "FACULTY" },
  STUDENT: { cls: "badge-navy", Icon: IconCheck, label: "STUDENT" },
  VISITOR: { cls: "badge-accent", Icon: IconVisit, label: "VISITOR" },
};

export function StatusBadge({ status }) {
  const entry = MAP[status] ?? { cls: "badge-neutral", Icon: IconAlert, label: status || "UNKNOWN" };
  const Icon = entry.Icon;
  return (
    <span className={`badge ${entry.cls}`}>
      <Icon size={13} />
      <span>{entry.label}</span>
    </span>
  );
}
