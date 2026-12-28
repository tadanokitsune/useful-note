import SwiftUI

/// Movable floating bar for the currently active pen/highlighter:
/// - Drag grip to move anywhere on screen (auto-switches to vertical layout near left/right edges!)
/// - 3 quick preset slots (width + optional color + solid/dashed/dotted)
/// - Editable color palette swatches
struct FloatingPenBarView: View {
    @ObservedObject var store: AppStore
    @State private var offset: CGSize = CGSize(width: 0, height: 14)
    @State private var dragStartOffset: CGSize = CGSize(width: 0, height: 14)
    @State private var isVertical: Bool = false
    @State private var showColorPicker: Bool = false
    @State private var pickedColor: Color = .blue

    private var activePenType: PenType {
        store.activeTool == .HIGHLIGHTER ? .HIGHLIGHTER : store.penSettings.penType
    }

    private var config: PenQuickBarConfig {
        store.preferences.barConfig(for: activePenType)
    }

    private var activeColorArgb: Int32 {
        store.activeTool == .HIGHLIGHTER ? store.highlighterSettings.colorArgb : store.penSettings.colorArgb
    }

    var body: some View {
        let content = Group {
            // Drag grip + orientation toggle
            Button {
                withAnimation(.spring(response: 0.25)) { isVertical.toggle() }
            } label: {
                Image(systemName: isVertical ? "ellipsis" : "line.3.horizontal")
                    .font(.caption.bold())
                    .foregroundStyle(.secondary)
                    .frame(width: 24, height: 24)
            }

            // 3 Width / Preset Slots (tap to apply, long-press to save current width/color/lineStyle)
            ForEach(0..<min(3, config.widthPresets.count), id: \.self) { idx in
                let w = config.widthPresets[idx]
                let isSel = config.selectedWidthIndex == idx
                let slotColor = (idx < config.presetColors.count ? config.presetColors[idx] : nil) ?? activeColorArgb
                Button {
                    applyPreset(idx)
                } label: {
                    VStack(spacing: 2) {
                        Capsule()
                            .fill(slotColor.swiftUIColor)
                            .frame(width: 18, height: max(2.0, min(10.0, CGFloat(w) * 0.9)))
                        Text(String(format: "%.1f", w))
                            .font(.system(size: 8, weight: .bold))
                            .foregroundStyle(.secondary)
                    }
                    .frame(width: 30, height: 30)
                    .background(isSel ? Color.accentColor.opacity(0.16) : Color.clear)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .stroke(isSel ? Color.accentColor : Color.clear, lineWidth: 1.5)
                    )
                }
                .contextMenu {
                    Button {
                        saveCurrentToPreset(idx)
                    } label: {
                        Label("現在の太さ・色・線種をスロット\(idx + 1)に保存", systemImage: "square.and.arrow.down")
                    }
                }
            }

            Divider().frame(width: isVertical ? 24 : 1, height: isVertical ? 1 : 22)

            // Palette color swatches
            ForEach(config.paletteColors, id: \.self) { argb in
                let isSel = argb == activeColorArgb
                Button {
                    selectColor(argb)
                } label: {
                    Circle()
                        .fill(argb.swiftUIColor)
                        .frame(width: 22, height: 22)
                        .overlay(
                            Circle()
                                .stroke(isSel ? Color.primary : Color.gray.opacity(0.3), lineWidth: isSel ? 2.5 : 1)
                                .padding(isSel ? -2 : 0)
                        )
                }
                .contextMenu {
                    if config.paletteColors.count > 1 {
                        Button(role: .destructive) {
                            removeColor(argb)
                        } label: {
                            Label("この色を削除", systemImage: "trash")
                        }
                    }
                }
            }

            // Add custom color button
            Button {
                pickedColor = activeColorArgb.swiftUIColor
                showColorPicker = true
            } label: {
                Image(systemName: "plus.circle")
                    .font(.system(size: 18))
                    .foregroundStyle(.secondary)
            }
            .popover(isPresented: $showColorPicker) {
                VStack(spacing: 12) {
                    ColorPicker("色を選択", selection: $pickedColor, supportsOpacity: false)
                        .labelsHidden()
                    Button("パレットに追加") {
                        let argb = UIColor(pickedColor).argbInt32
                        addColor(argb)
                        selectColor(argb)
                        showColorPicker = false
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
            }
        }

        Group {
            if isVertical {
                VStack(spacing: 8) { content }
            } else {
                HStack(spacing: 8) { content }
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 7)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .shadow(color: .black.opacity(0.14), radius: 10, y: 4)
        .offset(offset)
        .gesture(
            DragGesture()
                .onChanged { val in
                    offset = CGSize(
                        width: dragStartOffset.width + val.translation.width,
                        height: dragStartOffset.height + val.translation.height
                    )
                }
                .onEnded { _ in
                    dragStartOffset = offset
                    let screenW = UIScreen.main.bounds.width
                    if abs(offset.width) > screenW * 0.30 {
                        withAnimation(.spring(response: 0.25)) { isVertical = true }
                    }
                }
        )
    }

    private func applyPreset(_ idx: Int) {
        var cfg = config
        cfg.selectedWidthIndex = idx
        let w = cfg.widthPresets[idx]
        if store.activeTool == .HIGHLIGHTER {
            store.highlighterSettings.widthPt = w
        } else {
            store.penSettings.widthPt = w
            if idx < cfg.presetColors.count, let c = cfg.presetColors[idx] {
                store.penSettings.colorArgb = c
            }
            if idx < cfg.presetLineStyles.count {
                store.penSettings.lineStyle = cfg.presetLineStyles[idx]
            }
        }
        store.updatePreferences { $0.penBarConfigs[activePenType.rawValue] = cfg }
    }

    private func selectColor(_ argb: Int32) {
        if store.activeTool == .HIGHLIGHTER {
            store.highlighterSettings.colorArgb = argb
        } else {
            store.penSettings.colorArgb = argb
        }
    }

    private func addColor(_ argb: Int32) {
        var cfg = config
        if !cfg.paletteColors.contains(argb) {
            cfg.paletteColors.append(argb)
            store.updatePreferences { $0.penBarConfigs[activePenType.rawValue] = cfg }
        }
    }

    private func saveCurrentToPreset(_ idx: Int) {
        var cfg = config
        while cfg.widthPresets.count <= idx { cfg.widthPresets.append(2.0) }
        while cfg.presetColors.count <= idx { cfg.presetColors.append(nil) }
        while cfg.presetLineStyles.count <= idx { cfg.presetLineStyles.append(.SOLID) }
        if store.activeTool == .HIGHLIGHTER {
            cfg.widthPresets[idx] = store.highlighterSettings.widthPt
            cfg.presetColors[idx] = store.highlighterSettings.colorArgb
        } else {
            cfg.widthPresets[idx] = store.penSettings.widthPt
            cfg.presetColors[idx] = store.penSettings.colorArgb
            cfg.presetLineStyles[idx] = store.penSettings.lineStyle
        }
        cfg.selectedWidthIndex = idx
        store.updatePreferences { $0.penBarConfigs[activePenType.rawValue] = cfg }
        store.showBanner("スロット\(idx + 1)に現在のペン設定を保存しました")
    }

    private func removeColor(_ argb: Int32) {
        var cfg = config
        cfg.paletteColors.removeAll { $0 == argb }
        store.updatePreferences { $0.penBarConfigs[activePenType.rawValue] = cfg }
    }
}
