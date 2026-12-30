import React, { useState } from 'react';
import type {
  ActiveTool,
  AppPreferences,
  EraserMode,
  FingerRole,
  GestureAction,
  HighlighterSettings,
  InputMode,
  PenSettings,
  PenType,
  StabilizationLevel,
  StrokeLineStyle,
} from '../types/models';
import {
  argbToHex,
  ERASER_META,
  hexToArgb,
  PEN_META,
  stabilizationFromPercent,
  stabilizationToPercent,
} from '../types/models';
import { getTranslator } from '../i18n/translations';

interface SettingsModalProps {
  initialTab: 'pen' | 'input';
  activeTool: ActiveTool;
  penSettings: PenSettings;
  highlighterSettings: HighlighterSettings;
  eraserMode: EraserMode;
  eraserRadiusPt: number;
  preferences: AppPreferences;
  onClose: () => void;
  onSelectPenType: (pt: PenType) => void;
  onChangePenSettings: (patch: Partial<PenSettings>) => void;
  onChangeHighlighterSettings: (patch: Partial<HighlighterSettings>) => void;
  onChangeEraserMode: (mode: EraserMode) => void;
  onChangeEraserRadius: (r: number) => void;
  onUpdatePreferences: (patch: Partial<AppPreferences>) => void;
  onSetStabilizationForPen: (pt: PenType, lvl: Exclude<StabilizationLevel, 'CUSTOM'>) => void;
  onToggleTailFlickForPen: (pt: PenType, enabled: boolean) => void;
  onSaveCurrentToSlot: (idx: number) => void;
  onSelectQuickSlot: (idx: number) => void;
}

const PEN_TYPES: PenType[] = ['FOUNTAIN', 'BALLPOINT', 'BRUSH', 'PENCIL', 'HIGHLIGHTER'];

const FINGER_ROLES: { id: FingerRole; label: string; desc: string }[] = [
  { id: 'SCROLL_ONLY', label: 'スクロール専用', desc: '指1本で画面移動（誤筆記を完全防止）' },
  { id: 'SCROLL_AND_LONG_PRESS_TEXT', label: 'スクロール＋長押しPDF選択', desc: '指で移動、長押しでPDFテキスト操作' },
  { id: 'LASSO_SELECT', label: '指で投げ縄選択', desc: 'ペンで書きつつ指1本で即投げ縄' },
  { id: 'DRAW', label: '指でも筆記する', desc: 'ペンと指のどちらでもそのまま筆記' },
];

export const SettingsModal: React.FC<SettingsModalProps> = ({
  initialTab,
  activeTool,
  penSettings,
  highlighterSettings,
  eraserMode,
  eraserRadiusPt,
  preferences,
  onClose,
  onSelectPenType,
  onChangePenSettings,
  onChangeHighlighterSettings,
  onChangeEraserMode,
  onChangeEraserRadius,
  onUpdatePreferences,
  onSetStabilizationForPen,
  onToggleTailFlickForPen,
  onSaveCurrentToSlot,
  onSelectQuickSlot,
}) => {
  const [tab, setTab] = useState<'pen' | 'input'>(initialTab);
  const t = getTranslator(preferences.appLanguage);
  const currentPenType: PenType = activeTool === 'HIGHLIGHTER' ? 'HIGHLIGHTER' : penSettings.penType;
  const [stabEditPen, setStabEditPen] = useState<PenType>(currentPenType);

  const isHl = activeTool === 'HIGHLIGHTER';
  const curColor = isHl ? highlighterSettings.colorArgb : penSettings.colorArgb;
  const curWidth = isHl ? highlighterSettings.widthPt : penSettings.widthPt;
  const curAlpha = isHl ? highlighterSettings.alpha : penSettings.alpha;
  const meta = PEN_META[currentPenType];
  const barCfg = preferences.penBarConfigs[currentPenType];
  const stab = preferences.penStabilizations?.[stabEditPen] ?? preferences.stabilization;

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="tabs">
          <button className={`tab-btn ${tab === 'pen' ? 'active' : ''}`} onClick={() => setTab('pen')}>
            {t('tab_pen_color')}
          </button>
          <button className={`tab-btn ${tab === 'input' ? 'active' : ''}`} onClick={() => setTab('input')}>
            {t('tab_input_stab')}
          </button>
        </div>

        <div className="modal-body">
          {tab === 'pen' ? (
            activeTool === 'ERASER' ? (
              <>
                <div className="form-row">
                  <label>{t('eraser_type')}</label>
                  <div className="chip-row">
                    {(Object.keys(ERASER_META) as EraserMode[]).map((m) => (
                      <button
                        key={m}
                        className={`chip ${eraserMode === m ? 'active' : ''}`}
                        onClick={() => onChangeEraserMode(m)}
                      >
                        {t(`eraser_${m}`)}
                      </button>
                    ))}
                  </div>
                </div>
                <div className="form-row">
                  <label>{t('eraser_size')}: {Math.round(eraserRadiusPt)} pt</label>
                  <input
                    type="range"
                    min={5}
                    max={36}
                    value={eraserRadiusPt}
                    onChange={(e) => onChangeEraserRadius(parseFloat(e.target.value))}
                  />
                </div>
              </>
            ) : (
              <>
                <div className="form-row">
                  <label>{t('pen_type')}</label>
                  <div className="chip-row">
                    {PEN_TYPES.map((pt) => (
                      <button
                        key={pt}
                        className={`chip ${currentPenType === pt ? 'active' : ''}`}
                        onClick={() => onSelectPenType(pt)}
                      >
                        {t(`pen_${pt}`)}
                      </button>
                    ))}
                  </div>
                </div>

                {barCfg && (
                  <div className="form-row">
                    <div className="row-between">
                      <label>{t('saved_presets')}</label>
                      <button
                        className="btn-secondary small"
                        onClick={() => onSaveCurrentToSlot(barCfg.selectedWidthIndex ?? 1)}
                      >
                        {t('save_to_slot')} {(barCfg.selectedWidthIndex ?? 1) + 1}
                      </button>
                    </div>
                    <div className="chip-row">
                      {barCfg.widthPresets.slice(0, 3).map((w, idx) => {
                        const col = barCfg.presetColors?.[idx];
                        const st = isHl ? 'SOLID' : barCfg.presetLineStyles?.[idx] || 'SOLID';
                        const mark = st === 'DASHED' ? '╌' : st === 'DOTTED' ? '⋯' : '━';
                        return (
                          <button
                            key={idx}
                            className={`chip ${idx === barCfg.selectedWidthIndex ? 'active' : ''}`}
                            onClick={() => onSelectQuickSlot(idx)}
                          >
                            {col != null && (
                              <span
                                className="inline-dot"
                                style={{ background: argbToHex(col) }}
                              />
                            )}
                            {idx + 1}: {w.toFixed(1)}pt {mark}
                          </button>
                        );
                      })}
                    </div>
                  </div>
                )}

                {!isHl && (
                  <div className="form-row">
                    <label>{t('line_style')}</label>
                    <div className="chip-row">
                      {(['SOLID', 'DASHED', 'DOTTED'] as StrokeLineStyle[]).map((st) => (
                        <button
                          key={st}
                          className={`chip ${penSettings.lineStyle === st ? 'active' : ''}`}
                          onClick={() => onChangePenSettings({ lineStyle: st })}
                        >
                          {st === 'SOLID' ? '━━' : st === 'DASHED' ? '━ ━' : '・・・'} {t(`line_${st}`)}
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                <div className="form-row">
                  <label>{t('thickness')}: {curWidth.toFixed(1)} pt</label>
                  <input
                    type="range"
                    min={meta.minW}
                    max={meta.maxW}
                    step={0.1}
                    value={curWidth}
                    onChange={(e) => {
                      const v = parseFloat(e.target.value);
                      if (isHl) onChangeHighlighterSettings({ widthPt: v });
                      else onChangePenSettings({ widthPt: v });
                    }}
                  />
                </div>

                <div className="form-row">
                  <label>{t('opacity')}: {Math.round(curAlpha * 100)}%</label>
                  <input
                    type="range"
                    min={isHl ? 0.15 : 0.25}
                    max={isHl ? 0.65 : 1.0}
                    step={0.01}
                    value={curAlpha}
                    onChange={(e) => {
                      const v = parseFloat(e.target.value);
                      if (isHl) onChangeHighlighterSettings({ alpha: v });
                      else onChangePenSettings({ alpha: v });
                    }}
                  />
                </div>

                {isHl && (
                  <label className="switch-row">
                    <span>
                      <strong>{t('highlighter_straight')}</strong>
                    </span>
                    <input
                      type="checkbox"
                      checked={highlighterSettings.straightLineMode}
                      onChange={(e) => onChangeHighlighterSettings({ straightLineMode: e.target.checked })}
                    />
                  </label>
                )}

                <div className="form-row">
                  <label>{t('color')}</label>
                  <div className="row-gap">
                    <input
                      type="color"
                      value={argbToHex(curColor)}
                      onChange={(e) => {
                        const c = hexToArgb(e.target.value);
                        if (isHl) onChangeHighlighterSettings({ colorArgb: c });
                        else onChangePenSettings({ colorArgb: c });
                      }}
                      style={{ width: 44, height: 34, border: 'none', cursor: 'pointer' }}
                    />
                    <span className="muted">{argbToHex(curColor)}</span>
                  </div>
                </div>
              </>
            )
          ) : (
            <>
              <div className="form-row">
                <label>{t('input_mode')}</label>
                <div className="chip-row">
                  {(
                    [
                      ['AUTO', t('input_auto')],
                      ['FINGER', t('input_finger')],
                      ['STYLUS', t('input_stylus')],
                    ] as [InputMode, string][]
                  ).map(([m, label]) => (
                    <button
                      key={m}
                      className={`chip ${preferences.inputMode === m ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ inputMode: m })}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <div className="form-row">
                <label>{t('per_pen_stab')}</label>
                <div className="chip-row">
                  {PEN_TYPES.map((pt) => {
                    const s = preferences.penStabilizations?.[pt] ?? preferences.stabilization;
                    const pct = stabilizationToPercent(s);
                    return (
                      <button
                        key={pt}
                        className={`chip ${stabEditPen === pt ? 'active' : ''}`}
                        onClick={() => setStabEditPen(pt)}
                      >
                        {t(`pen_${pt}`)} ({pct}%)
                      </button>
                    );
                  })}
                </div>
              </div>

              <div className="form-row">
                <div className="row-between">
                  <label>{t(`pen_${stabEditPen}`)} — {t('stab_level')}</label>
                  <strong style={{ fontSize: 13, color: 'var(--accent)' }}>
                    {(() => {
                      const pct = stabilizationToPercent(stab);
                      return pct === 0 ? '0% (OFF)' : pct === 100 ? '100% (MAX)' : `${pct}%`;
                    })()}
                  </strong>
                </div>
                <input
                  type="range"
                  min={0}
                  max={100}
                  step={5}
                  value={stabilizationToPercent(stab)}
                  onChange={(e) => {
                    const pct = parseInt(e.target.value, 10);
                    const nextCfg = {
                      ...stabilizationFromPercent(pct, stab.tailFlickCorrection),
                      pressureSensitivity: stab.pressureSensitivity ?? 0.5,
                    };
                    onUpdatePreferences({
                      stabilization: nextCfg,
                      penStabilizations: {
                        ...(preferences.penStabilizations || {}),
                        [stabEditPen]: nextCfg,
                      },
                    });
                  }}
                />
                <div className="meter-ticks">
                  <span>0%</span>
                  <span>25%</span>
                  <span>50%</span>
                  <span>75%</span>
                  <span>100%</span>
                </div>
              </div>

              <div className="form-row">
                <div className="row-between">
                  <label>{t(`pen_${stabEditPen}`)} — 筆圧検知</label>
                  <strong style={{ fontSize: 13, color: 'var(--accent)' }}>
                    {(() => {
                      const pct = Math.round((stab.pressureSensitivity ?? (stabEditPen === 'BALLPOINT' || stabEditPen === 'HIGHLIGHTER' ? 0 : 0.5)) * 100);
                      return pct === 0 ? '0% (OFF)' : pct === 100 ? '100% (MAX)' : `${pct}%`;
                    })()}
                  </strong>
                </div>
                <input
                  type="range"
                  min={0}
                  max={100}
                  step={5}
                  value={Math.round((stab.pressureSensitivity ?? (stabEditPen === 'BALLPOINT' || stabEditPen === 'HIGHLIGHTER' ? 0 : 0.5)) * 100)}
                  onChange={(e) => {
                    const sens = parseInt(e.target.value, 10) / 100;
                    const nextCfg = { ...stab, pressureSensitivity: sens };
                    onUpdatePreferences({
                      penStabilizations: {
                        ...(preferences.penStabilizations || {}),
                        [stabEditPen]: nextCfg,
                      },
                    });
                  }}
                />
                <div className="meter-ticks">
                  <span>0%</span>
                  <span>25%</span>
                  <span>50%</span>
                  <span>75%</span>
                  <span>100%</span>
                </div>
              </div>

              <label className="switch-row">
                <span>
                  <strong>{t('tail_flick')} ({t(`pen_${stabEditPen}`)})</strong>
                </span>
                <input
                  type="checkbox"
                  checked={stab.tailFlickCorrection}
                  onChange={(e) => onToggleTailFlickForPen(stabEditPen, e.target.checked)}
                />
              </label>

              <label className="switch-row">
                <span>
                  <strong>{t('hold_to_snap')}</strong>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.holdToSnapEnabled}
                  onChange={(e) => onUpdatePreferences({ holdToSnapEnabled: e.target.checked })}
                />
              </label>

              <label className="switch-row">
                <span>
                  <strong>スクラッチ消し（塗りつぶして消去）</strong>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.scratchToEraseEnabled !== false}
                  onChange={(e) => onUpdatePreferences({ scratchToEraseEnabled: e.target.checked })}
                />
              </label>

              <div className="form-row">
                <label>ジェスチャー設定</label>
                {(
                  [
                    ['2本指タップ', 'twoFingerTapAction', preferences.twoFingerTapAction ?? 'UNDO'],
                    ['3本指タップ', 'threeFingerTapAction', preferences.threeFingerTapAction ?? 'REDO'],
                    ['3本指左スワイプ', 'threeFingerSwipeLeftAction', preferences.threeFingerSwipeLeftAction ?? 'UNDO'],
                    ['3本指右スワイプ', 'threeFingerSwipeRightAction', preferences.threeFingerSwipeRightAction ?? 'REDO'],
                  ] as const
                ).map(([label, key, val]) => (
                  <div
                    key={key}
                    style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, marginTop: 6 }}
                  >
                    <span style={{ fontSize: 13 }}>{label}</span>
                    <select
                      className="select-input"
                      value={val}
                      onChange={(e) => onUpdatePreferences({ [key]: e.target.value as GestureAction })}
                    >
                      <option value="NONE">なし (無効)</option>
                      <option value="UNDO">1つ戻る (Undo)</option>
                      <option value="REDO">1つ進む (Redo)</option>
                      <option value="FIT_ZOOM">表示をリセット</option>
                      <option value="TOGGLE_ERASER">消しゴムに切り替え</option>
                      <option value="TOGGLE_LASSO">投げ縄に切り替え</option>
                    </select>
                  </div>
                ))}
              </div>

              <label className="switch-row">
                <span>
                  <strong>{t('auto_fill_closed')}</strong>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.autoFillClosedShapes}
                  onChange={(e) => onUpdatePreferences({ autoFillClosedShapes: e.target.checked })}
                />
              </label>

              <div className="form-row">
                <label>ホーム画面の表示サイズ</label>
                <div className="chip-row">
                  {([
                    ['SMALL', '小'],
                    ['MEDIUM', '中'],
                    ['LARGE', '大'],
                  ] as const).map(([val, label]) => (
                    <button
                      key={val}
                      className={`chip ${(preferences.homeItemSize ?? 'MEDIUM') === val ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ homeItemSize: val })}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <label className="switch-row">
                <span>
                  <strong>{t('zoom_lock')}</strong>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.zoomLockEnabled}
                  onChange={(e) => onUpdatePreferences({ zoomLockEnabled: e.target.checked })}
                />
              </label>

              <div className="form-row">
                <label>{t('finger_role_title')}</label>
                <div className="chip-row">
                  {FINGER_ROLES.map((r) => (
                    <button
                      key={r.id}
                      className={`chip ${preferences.fingerRole === r.id ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ fingerRole: r.id })}
                    >
                      {t(`finger_${r.id}`)}
                    </button>
                  ))}
                </div>
              </div>

              <div className="form-row">
                <label>ページ表示方向</label>
                <div className="chip-row">
                  {(
                    [
                      ['VERTICAL', '上下に連続'],
                      ['HORIZONTAL', '左右に連続'],
                      ['SINGLE', '1ページ'],
                    ] as const
                  ).map(([dir, label]) => (
                    <button
                      key={dir}
                      className={`chip ${(preferences.pageScrollDirection || 'VERTICAL') === dir ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ pageScrollDirection: dir })}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <label className="switch-row">
                <span>
                  <strong>{t('bottom_toolbar')}</strong>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.bottomToolbarMode}
                  onChange={(e) => onUpdatePreferences({ bottomToolbarMode: e.target.checked })}
                />
              </label>

              <div className="form-row">
                <div className="row-between">
                  <label>{t('tool_order_title')}・表示切替</label>
                  <button
                    className="btn-secondary small"
                    onClick={() =>
                      onUpdatePreferences({
                        toolOrder: ['PEN', 'HIGHLIGHTER', 'ERASER', 'LASSO', 'TEXT', 'TAPE', 'LASER', 'HAND'],
                        hiddenTools: [],
                      })
                    }
                  >
                    初期化
                  </button>
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                  {(preferences.toolOrder?.length
                    ? preferences.toolOrder
                    : (['PEN', 'HIGHLIGHTER', 'ERASER', 'LASSO', 'TEXT', 'TAPE', 'LASER', 'HAND'] as ActiveTool[])
                  ).map((tool, idx, arr) => {
                    const hidden = (preferences.hiddenTools || []).includes(tool) && tool !== 'PEN';
                    const move = (dir: -1 | 1) => {
                      const next = [...arr];
                      const target = idx + dir;
                      if (target < 0 || target >= next.length) return;
                      [next[idx], next[target]] = [next[target], next[idx]];
                      onUpdatePreferences({ toolOrder: next });
                    };
                    const toggleVis = () => {
                      if (tool === 'PEN') return;
                      const cur = new Set<ActiveTool>(preferences.hiddenTools || []);
                      if (cur.has(tool)) cur.delete(tool);
                      else cur.add(tool);
                      onUpdatePreferences({ hiddenTools: Array.from(cur) });
                    };
                    return (
                      <div key={tool} className="row-between" style={{ padding: '4px 8px', background: 'var(--bg)', borderRadius: 8, opacity: hidden ? 0.55 : 1 }}>
                        <label style={{ display: 'flex', alignItems: 'center', gap: 8, cursor: tool === 'PEN' ? 'default' : 'pointer', fontSize: 13, fontWeight: 600 }}>
                          <input
                            type="checkbox"
                            checked={!hidden}
                            disabled={tool === 'PEN'}
                            onChange={toggleVis}
                          />
                          {t(`tool_${tool}`)}
                        </label>
                        <div className="row-gap">
                          <button className="btn-secondary small" disabled={idx === 0} onClick={() => move(-1)}>
                            ▲
                          </button>
                          <button className="btn-secondary small" disabled={idx === arr.length - 1} onClick={() => move(1)}>
                            ▼
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>

              <div className="form-row">
                <label>{t('language')}</label>
                <div className="chip-row">
                  {(
                    [
                      ['SYSTEM', '自動 / Auto'],
                      ['JA', '日本語'],
                      ['EN', 'English'],
                      ['ZH_CN', '简体中文'],
                      ['ZH_TW', '繁體中文'],
                      ['KO', '한국어'],
                      ['ES', 'Español'],
                      ['FR', 'Français'],
                      ['DE', 'Deutsch'],
                    ] as const
                  ).map(([code, label]) => (
                    <button
                      key={code}
                      className={`chip ${(preferences.appLanguage || 'SYSTEM') === code ? 'active' : ''}`}
                      onClick={() => onUpdatePreferences({ appLanguage: code })}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <label className="switch-row">
                <span>
                  <strong>{t('dark_mode')}</strong>
                </span>
                <input
                  type="checkbox"
                  checked={preferences.darkMode}
                  onChange={(e) => onUpdatePreferences({ darkMode: e.target.checked })}
                />
              </label>
            </>
          )}
        </div>

        <div className="modal-actions">
          <button className="btn-primary" onClick={onClose}>
            {t('close')}
          </button>
        </div>
      </div>
    </div>
  );
};
