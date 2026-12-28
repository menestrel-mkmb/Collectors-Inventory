import { ReactNode, useState } from 'react';
import { Modal } from './Modal';

interface ConfirmDialogProps {
  open: boolean;
  title: string;
  children: ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  danger?: boolean;
  busy?: boolean;
  onConfirm: () => Promise<void> | void;
  onCancel: () => void;
}

export function ConfirmDialog({
  open,
  title,
  children,
  confirmLabel,
  cancelLabel = 'Cancelar',
  danger = false,
  busy = false,
  onConfirm,
  onCancel,
}: ConfirmDialogProps) {
  const [working, setWorking] = useState(false);
  const isBusy = busy || working;

  const handleConfirm = async () => {
    try {
      setWorking(true);
      await onConfirm();
    } finally {
      setWorking(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => {
        if (!isBusy) onCancel();
      }}
      title={title}
      size="sm"
      describeBody
      footer={
        <>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={onCancel}
            disabled={isBusy}
            data-autofocus
          >
            {cancelLabel}
          </button>
          <button
            type="button"
            className={`btn ${danger ? 'btn-danger' : 'btn-primary'}`}
            onClick={() => void handleConfirm()}
            disabled={isBusy}
          >
            {isBusy ? 'Processando…' : confirmLabel}
          </button>
        </>
      }
    >
      <div className="confirm-body">{children}</div>
    </Modal>
  );
}
