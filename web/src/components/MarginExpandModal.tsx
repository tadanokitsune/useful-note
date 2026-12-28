import React, { useState } from 'react';

interface MarginExpandModalProps {
  onCancel: () => void;
  onApply: (topPt: number, bottomPt: number, leftPt: number, rightPt: number) => void;
}

export const MarginExpandModal: React.FC<MarginExpandModalProps> = ({ onCancel, onApply }) => {
  const [top, setTop] = useState(0);
  const [bottom, setBottom] = useState(140);
  const [left, setLeft] = useState(0);
  const [right, setRight] = useState(0);

  return (
    <div className="modal-backdrop" onClick={onCancel}>
      <div className="modal-card small" onClick={(e) => e.stopPropagation()}>
        <h3>ページの余白を拡張</h3>
        <div className="modal-body">
          <div className="form-row">
            <label>上に拡張: +{top} pt</label>
            <input type="range" min={0} max={300} step={20} value={top} onChange={(e) => setTop(+e.target.value)} />
          </div>
          <div className="form-row">
            <label>下に拡張: +{bottom} pt</label>
            <input type="range" min={0} max={400} step={20} value={bottom} onChange={(e) => setBottom(+e.target.value)} />
          </div>
          <div className="form-row">
            <label>左に拡張: +{left} pt</label>
            <input type="range" min={0} max={300} step={20} value={left} onChange={(e) => setLeft(+e.target.value)} />
          </div>
          <div className="form-row">
            <label>右に拡張: +{right} pt</label>
            <input type="range" min={0} max={300} step={20} value={right} onChange={(e) => setRight(+e.target.value)} />
          </div>
        </div>
        <div className="modal-actions">
          <button className="btn-secondary" onClick={onCancel}>
            キャンセル
          </button>
          <button
            className="btn-primary"
            onClick={() => {
              if (top + bottom + left + right > 0) onApply(top, bottom, left, right);
              else onCancel();
            }}
          >
            余白を追加
          </button>
        </div>
      </div>
    </div>
  );
};
