import React, { useState, useRef } from 'react';
import { GripVertical, Plus, Pipette, RotateCw } from 'lucide-react';
import type { PenQuickBarConfig, PenType, StrokeLineStyle } from '../types/models';
import { argbToHex, hexToArgb, PEN_META } from '../types/models';

interface FloatingPenBarProps {
  penType: PenType;
  config: PenQuickBarConfig;
  currentColorArgb: number;
  currentWidthPt: number;
  currentLineStyle: StrokeLineStyle;
  isEyedropperActive: boolean;
  onToggleEyedropper: () => void;
  onSelectSlot: (idx: number) => void;
  onUpdateSlot: (idx: number, widthPt: number, colorArgb: number | null, lineStyle: StrokeLineStyle) => void;
  onSelectColor: (argb: number) => void;
  onAddPaletteColor: (argb: number) => void;
  onRemovePaletteColor: (argb: number) => void;
}

export const FloatingPenBar: React.FC<FloatingPenBarProps> = ({
  penType,
  config,
  currentColorArgb,
  currentWidthPt,
  currentLineStyle,
  isEyedropperActive,
  onToggleEyedropper,
  onSelectSlot,
  onUpdateSlot,
  onSelectColor,
  onAddPaletteColor,
  onRemovePaletteColor,
}) => {
  const [pos, setPos] = useState({ x: 16, y: 12 });
  const [isVertical, setIsVertical] = useState(false);
  const [isCollapsed, setIsCollapsed] = useState(false);
  const [editingSlot, setEditingSlot] = useState<number>(-1);
  const [showAddColor, setShowAddColor] = useState(false);
  const [newColorHex, setNewColorHex] = useState(argbToHex(currentColorArgb));
  const dragRef = useRef<{ startX: number; startY: number; origX: number; origY: number; moved: boolean } | null>(null);

  const meta = PEN_META[penType];
  const widths = config.widthPresets?.length >= 3 ? config.widthPresets : [meta.minW + 0.5, meta.defaultW, meta.defaultW * 2];

  const onDragStart = (e: React.PointerEvent) => {
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    dragRef.current = { startX: e.clientX, startY: e.clientY, origX: pos.x, origY: pos.y, moved: false };
  };
  const onDragMove = (e: React.PointerEvent) => {
    if (!dragRef.current) return;
    const dx = e.clientX - dragRef.current.startX;
    const dy = e.clientY - dragRef.current.startY;
    if (Math.hypot(dx, dy) > 4) dragRef.current.moved = true;
    const nx = Math.max(8, Math.min(window.innerWidth - 64, dragRef.current.origX + dx));
    const ny = Math.max(8, Math.min(window.innerHeight - 160, dragRef.current.origY + dy));
    setPos({ x: nx, y: ny });
    if (!isCollapsed) {
      if (nx < 48 || nx > window.innerWidth - 110) setIsVertical(true);
      else if (nx > 120 && nx < window.innerWidth - 220) setIsVertical(false);
    }
  };
  const onDragEnd = () => {
    if (dragRef.current && !dragRef.current.moved) {
      setIsCollapsed((c) => !c);
    }
    dragRef.current = null;
  };

  const slotColor = (idx: number): number | null => config.presetColors?.[idx] ?? null;
  const slotStyle = (idx: number): StrokeLineStyle =>
    penType === 'HIGHLIGHTER' ? 'SOLID' : (config.presetLineStyles?.[idx] ?? 'SOLID');

  return (
    <>
      <div
        className={`floating-pen-bar ${isVertical ? 'vertical' : 'horizontal'} ${isCollapsed ? 'collapsed' : ''}`}
        style={{ left: pos.x, top: pos.y }}
      >
        <button
          className="fpb-handle"
          title="ドラッグで移動 / タップで折りたたみ"
          onPointerDown={onDragStart}
          onPointerMove={onDragMove}
          onPointerUp={onDragEnd}
        >
          {isCollapsed ? (
            <span className="fpb-collapsed-dot" style={{ background: argbToHex(currentColorArgb) }} />
          ) : (
            <GripVertical size={15} />
          )}
        </button>

        {!isCollapsed && (
          <>
            <div className={`fpb-group ${isVertical ? 'col' : 'row'}`}>
              {widths.slice(0, 3).map((w, idx) => {
                const selected = idx === (config.selectedWidthIndex ?? 1);
                const col = slotColor(idx) ?? currentColorArgb;
                const st = slotStyle(idx);
                const ratio = Math.max(0, Math.min(1, (w - meta.minW) / Math.max(0.1, meta.maxW - meta.minW)));
                const lineH = 2 + ratio * 5;
                return (
                  <button
                    key={idx}
                    className={`fpb-slot ${selected ? 'active' : ''}`}
                    title="タップで切替 / 選択中を再タップで太さ・色・線種を編集"
                    onClick={() => (selected ? setEditingSlot(idx) : onSelectSlot(idx))}
                  >
                    <svg width="24" height="14" viewBox="0 0 24 14">
                      <line
                        x1="2"
                        y1="7"
                        x2="22"
                        y2="7"
                        stroke={argbToHex(col)}
                        strokeWidth={lineH}
                        strokeLinecap="round"
                        strokeDasharray={st === 'DASHED' ? '5 3' : st === 'DOTTED' ? '0.5 4.5' : undefined}
                      />
                    </svg>
                    <span className="fpb-slot-label">{w.toFixed(1)}</span>
                  </button>
                );
              })}
            </div>

            <div className={isVertical ? 'fpb-divider-h' : 'fpb-divider-v'} />

            <div className={`fpb-palette ${isVertical ? 'col' : 'row'}`}>
              {(config.paletteColors || []).map((argb) => (
                <button
                  key={argb}
                  className={`fpb-color-dot ${argb === currentColorArgb ? 'active' : ''}`}
                  style={{ background: argbToHex(argb) }}
                  title="クリックで選択 / 右クリックで削除"
                  onClick={() => onSelectColor(argb)}
                  onContextMenu={(e) => {
                    e.preventDefault();
                    onRemovePaletteColor(argb);
                  }}
                />
              ))}
            </div>

            <button
              className="fpb-icon-btn"
              title="パレットに色を追加"
              onClick={() => {
                setNewColorHex(argbToHex(currentColorArgb));
                setShowAddColor(true);
              }}
            >
              <Plus size={14} />
            </button>

            <button
              className={`fpb-icon-btn ${isEyedropperActive ? 'active' : ''}`}
              title="スポイトで色を取得"
              onClick={onToggleEyedropper}
            >
              <Pipette size={14} />
            </button>

            <button
              className="fpb-icon-btn"
              title="縦横切替"
              onClick={() => setIsVertical((v) => !v)}
            >
              <RotateCw size={13} />
            </button>
          </>
        )}
      </div>

      {/* Preset Slot Editor Modal */}
      {editingSlot >= 0 && (
        <div className="modal-backdrop" onClick={() => setEditingSlot(-1)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()}>
            <h3>{meta.labelJa} プリセット {editingSlot + 1}</h3>
            <div className="form-row">
              <label>太さ: {widths[editingSlot].toFixed(1)} pt</label>
              <input
                type="range"
                min={meta.minW}
                max={meta.maxW}
                step={0.1}
                value={widths[editingSlot]}
                onChange={(e) =>
                  onUpdateSlot(editingSlot, parseFloat(e.target.value), slotColor(editingSlot), slotStyle(editingSlot))
                }
              />
            </div>

            {penType !== 'HIGHLIGHTER' && (
              <div className="form-row">
                <label>線の種類</label>
                <div className="chip-row">
                  {(['SOLID', 'DASHED', 'DOTTED'] as StrokeLineStyle[]).map((st) => (
                    <button
                      key={st}
                      className={`chip ${slotStyle(editingSlot) === st ? 'active' : ''}`}
                      onClick={() => onUpdateSlot(editingSlot, widths[editingSlot], slotColor(editingSlot), st)}
                    >
                      {st === 'SOLID' ? '━━ 実線' : st === 'DASHED' ? '━ ━ 破線' : '・・・ 点線'}
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div className="form-row">
              <div className="row-between">
                <label>保存する色</label>
                <button
                  className="text-btn"
                  onClick={() =>
                    onUpdateSlot(
                      editingSlot,
                      currentWidthPt,
                      currentColorArgb,
                      penType === 'HIGHLIGHTER' ? 'SOLID' : currentLineStyle
                    )
                  }
                >
                  現在のペンを取込
                </button>
              </div>
              <div className="chip-row">
                <button
                  className={`chip ${slotColor(editingSlot) === null ? 'active' : ''}`}
                  onClick={() => onUpdateSlot(editingSlot, widths[editingSlot], null, slotStyle(editingSlot))}
                >
                  色固定なし
                </button>
                {(config.paletteColors || []).map((argb) => (
                  <button
                    key={argb}
                    className={`fpb-color-dot ${slotColor(editingSlot) === argb ? 'active' : ''}`}
                    style={{ background: argbToHex(argb) }}
                    onClick={() => onUpdateSlot(editingSlot, widths[editingSlot], argb, slotStyle(editingSlot))}
                  />
                ))}
              </div>
            </div>

            <div className="modal-actions">
              <button className="btn-primary" onClick={() => setEditingSlot(-1)}>
                完了
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Add Palette Color Modal */}
      {showAddColor && (
        <div className="modal-backdrop" onClick={() => setShowAddColor(false)}>
          <div className="modal-card small" onClick={(e) => e.stopPropagation()}>
            <h3>パレットに色を追加</h3>
            <div className="row-gap">
              <input
                type="color"
                value={newColorHex}
                onChange={(e) => setNewColorHex(e.target.value)}
                style={{ width: 56, height: 40, border: 'none', cursor: 'pointer' }}
              />
              <span>{newColorHex.toUpperCase()}</span>
            </div>
            <div className="modal-actions">
              <button className="btn-secondary" onClick={() => setShowAddColor(false)}>
                キャンセル
              </button>
              <button
                className="btn-primary"
                onClick={() => {
                  onAddPaletteColor(hexToArgb(newColorHex));
                  setShowAddColor(false);
                }}
              >
                追加
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
