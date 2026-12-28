import React, { useState } from 'react';

interface ImageCropModalProps {
  imageSrc: string;
  onCancel: () => void;
  onApplyCrop: (croppedDataUrl: string, newAspect: number) => void;
}

export const ImageCropModal: React.FC<ImageCropModalProps> = ({ imageSrc, onCancel, onApplyCrop }) => {
  const [leftPct, setLeftPct] = useState(0);
  const [rightPct, setRightPct] = useState(0);
  const [topPct, setTopPct] = useState(0);
  const [bottomPct, setBottomPct] = useState(0);

  const handleApply = () => {
    const img = new Image();
    img.onload = () => {
      const sx = Math.round((img.width * leftPct) / 100);
      const sy = Math.round((img.height * topPct) / 100);
      const sw = Math.max(8, Math.round((img.width * (100 - leftPct - rightPct)) / 100));
      const sh = Math.max(8, Math.round((img.height * (100 - topPct - bottomPct)) / 100));
      const canvas = document.createElement('canvas');
      canvas.width = sw;
      canvas.height = sh;
      const ctx = canvas.getContext('2d')!;
      ctx.drawImage(img, sx, sy, sw, sh, 0, 0, sw, sh);
      onApplyCrop(canvas.toDataURL('image/png'), sh / Math.max(1, sw));
    };
    img.src = imageSrc;
  };

  return (
    <div className="modal-backdrop" onClick={onCancel}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <h3>画像をトリミング</h3>
        <div className="modal-body">
          <div
            style={{
              position: 'relative',
              maxHeight: 240,
              overflow: 'hidden',
              borderRadius: 10,
              background: '#0f172a',
              display: 'flex',
              justifyContent: 'center',
            }}
          >
            <img
              src={imageSrc}
              alt="crop preview"
              style={{
                maxWidth: '100%',
                maxHeight: 240,
                clipPath: `inset(${topPct}% ${rightPct}% ${bottomPct}% ${leftPct}%)`,
              }}
            />
          </div>
          <div className="form-row">
            <label>上をカット: {topPct}%</label>
            <input type="range" min={0} max={Math.max(0, 90 - bottomPct)} value={topPct} onChange={(e) => setTopPct(+e.target.value)} />
          </div>
          <div className="form-row">
            <label>下をカット: {bottomPct}%</label>
            <input type="range" min={0} max={Math.max(0, 90 - topPct)} value={bottomPct} onChange={(e) => setBottomPct(+e.target.value)} />
          </div>
          <div className="form-row">
            <label>左をカット: {leftPct}%</label>
            <input type="range" min={0} max={Math.max(0, 90 - rightPct)} value={leftPct} onChange={(e) => setLeftPct(+e.target.value)} />
          </div>
          <div className="form-row">
            <label>右をカット: {rightPct}%</label>
            <input type="range" min={0} max={Math.max(0, 90 - leftPct)} value={rightPct} onChange={(e) => setRightPct(+e.target.value)} />
          </div>
        </div>
        <div className="modal-actions">
          <button className="btn-secondary" onClick={onCancel}>
            キャンセル
          </button>
          <button className="btn-primary" onClick={handleApply}>
            トリミングを適用
          </button>
        </div>
      </div>
    </div>
  );
};
