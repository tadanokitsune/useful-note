import SwiftUI

/// Visual New Notebook sheet matching Android's rich Cover & Paper live-preview design.
struct NewNotebookSheet: View {
    @ObservedObject var store: AppStore
    let initialFolder: String
    let availableFolders: [String]
    @Environment(\.dismiss) private var dismiss

    @State private var title: String = ""
    @State private var activeTab: Int = 1 // 0 = Cover, 1 = Paper
    @State private var hasCover: Bool = true
    @State private var selectedCover: CoverTemplate = .KRAFT_BLUE
    @State private var customCoverImage: UIImage? = nil
    @State private var showCoverPhotoPicker: Bool = false
    @State private var paperSize: PaperSize = .A4
    @State private var orientation: PaperOrientation = .PORTRAIT
    @State private var template: PaperTemplate = .GRID_5MM
    @State private var bgColor: PaperBackgroundColor = .WHITE
    @State private var selectedFolder: String = ""

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 18) {
                    // 1. Live Cover & Paper Preview Tabs (matches Android NewNotebookDialog!)
                    HStack(spacing: 16) {
                        previewTabButton(
                            isSelected: activeTab == 0,
                            label: !hasCover ? store.tr("no_cover") : (customCoverImage != nil ? "カスタム画像" : selectedCover.labelJa),
                            tabTitle: store.tr("cover")
                        ) {
                            if hasCover {
                                if let img = customCoverImage {
                                    Image(uiImage: img)
                                        .resizable()
                                        .scaledToFill()
                                        .clipShape(RoundedRectangle(cornerRadius: 8))
                                } else {
                                    coverMiniCard(selectedCover)
                                }
                            } else {
                                RoundedRectangle(cornerRadius: 8)
                                    .strokeBorder(style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                                    .foregroundStyle(.secondary)
                                    .overlay(Text(store.tr("no_cover")).font(.caption2).foregroundStyle(.secondary))
                            }
                        } action: { activeTab = 0 }

                        previewTabButton(isSelected: activeTab == 1, label: template.labelJa, tabTitle: store.tr("paper")) {
                            PaperMiniPreviewView(template: template, bgColor: bgColor)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color.gray.opacity(0.35), lineWidth: 1))
                        } action: { activeTab = 1 }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 12)

                    // 2. Title & Folder Row
                    VStack(spacing: 10) {
                        TextField("ノートタイトル（例: 数学ノート）", text: $title)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(Color(.secondarySystemBackground))
                            .clipShape(RoundedRectangle(cornerRadius: 10))

                        HStack {
                            Text(store.tr("folder")).font(.subheadline).foregroundStyle(.secondary)
                            Spacer()
                            Menu {
                                Button(store.tr("none")) { selectedFolder = "" }
                                ForEach(availableFolders, id: \.self) { f in
                                    Button(f) { selectedFolder = f }
                                }
                            } label: {
                                HStack(spacing: 4) {
                                    Text(selectedFolder.isEmpty ? store.tr("none") : selectedFolder)
                                    Image(systemName: "chevron.down").font(.caption2)
                                }
                                .font(.subheadline.weight(.semibold))
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .background(Color(.secondarySystemBackground))
                                .clipShape(Capsule())
                            }
                        }
                    }
                    .padding(.horizontal, 16)

                    Divider()

                    // 3. Tab Content
                    if activeTab == 0 {
                        VStack(alignment: .leading, spacing: 12) {
                            Toggle("表紙をつける", isOn: $hasCover)
                                .padding(.horizontal, 16)

                            if hasCover {
                                Button {
                                    showCoverPhotoPicker = true
                                } label: {
                                    HStack(spacing: 8) {
                                        Image(systemName: "photo.on.rectangle.angled")
                                        Text(customCoverImage != nil ? "表紙画像を変更する" : "自分の画像を表紙に選ぶ")
                                            .font(.subheadline.weight(.semibold))
                                        Spacer()
                                        if customCoverImage != nil {
                                            Image(systemName: "checkmark.circle.fill")
                                                .foregroundStyle(Color.accentColor)
                                        }
                                    }
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 11)
                                    .background(Color.accentColor.opacity(0.10))
                                    .clipShape(RoundedRectangle(cornerRadius: 12))
                                }
                                .padding(.horizontal, 16)

                                LazyVGrid(columns: [GridItem(.adaptive(minimum: 84), spacing: 12)], spacing: 14) {
                                    ForEach(CoverTemplate.allCases) { cover in
                                        let isSel = customCoverImage == nil && selectedCover == cover
                                        VStack(spacing: 5) {
                                            coverMiniCard(cover)
                                                .frame(height: 104)
                                                .overlay(
                                                    RoundedRectangle(cornerRadius: 8)
                                                        .stroke(isSel ? Color.accentColor : Color.clear, lineWidth: 3)
                                                )
                                            Text(cover.labelJa)
                                                .font(.caption2.weight(isSel ? .bold : .regular))
                                                .foregroundStyle(isSel ? Color.accentColor : .primary)
                                                .lineLimit(1)
                                        }
                                        .onTapGesture {
                                            customCoverImage = nil
                                            selectedCover = cover
                                        }
                                    }
                                }
                                .padding(.horizontal, 16)
                            }
                        }
                    } else {
                        VStack(alignment: .leading, spacing: 16) {
                            // Size & Orientation pills
                            VStack(alignment: .leading, spacing: 8) {
                                Text("用紙サイズ・向き").font(.caption.bold()).foregroundStyle(.secondary)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 8) {
                                        ForEach(PaperSize.allCases) { sz in
                                            let isSel = paperSize == sz
                                            Button(sz.label) { paperSize = sz }
                                                .font(.caption.bold())
                                                .padding(.horizontal, 12).padding(.vertical, 7)
                                                .background(isSel ? Color.accentColor : Color(.secondarySystemBackground))
                                                .foregroundStyle(isSel ? .white : .primary)
                                                .clipShape(Capsule())
                                        }
                                        Divider().frame(height: 22)
                                        Button {
                                            orientation = .PORTRAIT
                                        } label: {
                                            Label("縦", systemImage: "rectangle.portrait")
                                                .font(.caption.bold())
                                                .padding(.horizontal, 10).padding(.vertical, 7)
                                                .background(orientation == .PORTRAIT ? Color.accentColor : Color(.secondarySystemBackground))
                                                .foregroundStyle(orientation == .PORTRAIT ? .white : .primary)
                                                .clipShape(Capsule())
                                        }
                                        Button {
                                            orientation = .LANDSCAPE
                                        } label: {
                                            Label("横", systemImage: "rectangle")
                                                .font(.caption.bold())
                                                .padding(.horizontal, 10).padding(.vertical, 7)
                                                .background(orientation == .LANDSCAPE ? Color.accentColor : Color(.secondarySystemBackground))
                                                .foregroundStyle(orientation == .LANDSCAPE ? .white : .primary)
                                                .clipShape(Capsule())
                                        }
                                    }
                                }
                            }
                            .padding(.horizontal, 16)

                            // Paper Background Color Swatches
                            VStack(alignment: .leading, spacing: 8) {
                                Text("用紙カラー").font(.caption.bold()).foregroundStyle(.secondary)
                                HStack(spacing: 14) {
                                    ForEach(PaperBackgroundColor.allCases) { c in
                                        let isSel = bgColor == c
                                        VStack(spacing: 4) {
                                            Circle()
                                                .fill(c.argb.swiftUIColor)
                                                .frame(width: 34, height: 34)
                                                .overlay(Circle().stroke(isSel ? Color.accentColor : Color.gray.opacity(0.4), lineWidth: isSel ? 3 : 1))
                                            Text(c.labelJa)
                                                .font(.caption2.weight(isSel ? .bold : .regular))
                                        }
                                        .onTapGesture { bgColor = c }
                                    }
                                }
                            }
                            .padding(.horizontal, 16)

                            // Visual Paper Template Grid (matches Android!)
                            VStack(alignment: .leading, spacing: 8) {
                                Text("用紙テンプレート").font(.caption.bold()).foregroundStyle(.secondary)
                                LazyVGrid(columns: [GridItem(.adaptive(minimum: 84), spacing: 12)], spacing: 14) {
                                    ForEach(PaperTemplate.allCases) { tmpl in
                                        let isSel = template == tmpl
                                        VStack(spacing: 5) {
                                            PaperMiniPreviewView(template: tmpl, bgColor: bgColor)
                                                .frame(height: 100)
                                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                                .overlay(
                                                    RoundedRectangle(cornerRadius: 8)
                                                        .stroke(isSel ? Color.accentColor : Color.gray.opacity(0.35), lineWidth: isSel ? 3 : 1)
                                                )
                                            Text(tmpl.labelJa)
                                                .font(.caption2.weight(isSel ? .bold : .regular))
                                                .foregroundStyle(isSel ? Color.accentColor : .primary)
                                                .lineLimit(1)
                                        }
                                        .onTapGesture { template = tmpl }
                                    }
                                }
                            }
                            .padding(.horizontal, 16)
                        }
                    }
                }
                .padding(.bottom, 24)
            }
            .navigationTitle(store.tr("new_note"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(store.tr("cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(store.tr("create")) {
                        store.createNotebook(
                            title: title,
                            size: paperSize,
                            orientation: orientation,
                            template: template,
                            bg: bgColor,
                            folder: selectedFolder,
                            cover: hasCover ? selectedCover : nil,
                            customCoverImage: hasCover ? customCoverImage : nil
                        )
                        dismiss()
                    }
                    .font(.body.bold())
                }
            }
            .onAppear {
                selectedFolder = initialFolder
                paperSize = store.preferences.defaultPaperSize
                template = store.preferences.defaultPaperTemplate
                bgColor = store.preferences.defaultPaperBg
            }
            .sheet(isPresented: $showCoverPhotoPicker) {
                PhotoLibraryPicker { img in
                    customCoverImage = img
                    hasCover = true
                }
            }
        }
    }

    private func previewTabButton<Content: View>(
        isSelected: Bool,
        label: String,
        tabTitle: String,
        @ViewBuilder preview: () -> Content,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Text(tabTitle)
                    .font(.caption.bold())
                    .foregroundStyle(isSelected ? Color.accentColor : .secondary)
                preview()
                    .frame(width: 78, height: 102)
                Text(label)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 10)
            .background(isSelected ? Color.accentColor.opacity(0.10) : Color(.secondarySystemBackground))
            .clipShape(RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(isSelected ? Color.accentColor : Color.clear, lineWidth: 2))
        }
        .buttonStyle(.plain)
    }

    private func coverMiniCard(_ cover: CoverTemplate) -> some View {
        ZStack(alignment: .leading) {
            LinearGradient(colors: [cover.primaryColor, cover.primaryColor.opacity(0.82)], startPoint: .topLeading, endPoint: .bottomTrailing)
            Rectangle().fill(cover.accentColor.opacity(0.5)).frame(width: 10)
            RoundedRectangle(cornerRadius: 4)
                .fill(Color.white.opacity(0.28))
                .frame(height: 16)
                .padding(.leading, 18)
                .padding(.trailing, 8)
        }
        .clipShape(RoundedRectangle(cornerRadius: 8))
    }
}

/// Live vector mini preview of each paper template (Grid, Ruled, Dotted, Cornell, Music, Checklist).
private struct PaperMiniPreviewView: View {
    let template: PaperTemplate
    let bgColor: PaperBackgroundColor

    var body: some View {
        Canvas { ctx, size in
            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .color(bgColor.argb.swiftUIColor))
            let lineCol = Color(bgColor.lineColor)
            switch template {
            case .BLANK:
                break
            case .GRID_5MM:
                var path = Path()
                var x: CGFloat = 10
                while x < size.width { path.move(to: CGPoint(x: x, y: 0)); path.addLine(to: CGPoint(x: x, y: size.height)); x += 10 }
                var y: CGFloat = 10
                while y < size.height { path.move(to: CGPoint(x: 0, y: y)); path.addLine(to: CGPoint(x: size.width, y: y)); y += 10 }
                ctx.stroke(path, with: .color(lineCol), lineWidth: 0.7)
            case .RULED_7MM, .RULED_8MM:
                let step: CGFloat = template == .RULED_7MM ? 10 : 13
                var path = Path()
                var y: CGFloat = 14
                while y < size.height - 6 { path.move(to: CGPoint(x: 6, y: y)); path.addLine(to: CGPoint(x: size.width - 6, y: y)); y += step }
                ctx.stroke(path, with: .color(lineCol), lineWidth: 0.8)
            case .DOTTED_5MM:
                var y: CGFloat = 10
                while y < size.height {
                    var x: CGFloat = 10
                    while x < size.width {
                        ctx.fill(Path(ellipseIn: CGRect(x: x - 1, y: y - 1, width: 2, height: 2)), with: .color(lineCol))
                        x += 10
                    }
                    y += 10
                }
            case .CORNELL:
                var path = Path()
                path.move(to: CGPoint(x: 4, y: 16)); path.addLine(to: CGPoint(x: size.width - 4, y: 16))
                path.move(to: CGPoint(x: size.width * 0.3, y: 16)); path.addLine(to: CGPoint(x: size.width * 0.3, y: size.height * 0.8))
                path.move(to: CGPoint(x: 4, y: size.height * 0.8)); path.addLine(to: CGPoint(x: size.width - 4, y: size.height * 0.8))
                ctx.stroke(path, with: .color(lineCol), lineWidth: 1.0)
            case .MUSIC_STAFF:
                var path = Path()
                for base in stride(from: CGFloat(14), to: size.height - 14, by: 28) {
                    for i in 0..<5 {
                        let y = base + CGFloat(i) * 3.2
                        path.move(to: CGPoint(x: 6, y: y)); path.addLine(to: CGPoint(x: size.width - 6, y: y))
                    }
                }
                ctx.stroke(path, with: .color(lineCol), lineWidth: 0.6)
            case .CHECKLIST:
                var path = Path()
                var y: CGFloat = 14
                while y < size.height - 8 {
                    path.addRect(CGRect(x: 8, y: y - 5, width: 6, height: 6))
                    path.move(to: CGPoint(x: 18, y: y)); path.addLine(to: CGPoint(x: size.width - 6, y: y))
                    y += 13
                }
                ctx.stroke(path, with: .color(lineCol), lineWidth: 0.8)
            }
        }
    }
}
