import SwiftUI

struct NewNotebookSheet: View {
    @ObservedObject var store: AppStore
    let initialFolder: String
    let availableFolders: [String]
    @Environment(\.dismiss) private var dismiss

    @State private var title: String = ""
    @State private var activeTab: Int = 0 // 0 = Cover, 1 = Paper
    @State private var hasCover: Bool = true
    @State private var selectedCover: CoverTemplate = .KRAFT_BLUE
    @State private var paperSize: PaperSize = .A4
    @State private var orientation: PaperOrientation = .PORTRAIT
    @State private var template: PaperTemplate = .GRID_5MM
    @State private var bgColor: PaperBackgroundColor = .WHITE
    @State private var selectedFolder: String = ""

    var body: some View {
        NavigationView {
            Form {
                Section {
                    Picker("", selection: $activeTab) {
                        Text(store.tr("cover")).tag(0)
                        Text(store.tr("paper")).tag(1)
                    }
                    .pickerStyle(.segmented)

                    TextField("ノートタイトル", text: $title)

                    Picker(store.tr("folder"), selection: $selectedFolder) {
                        Text(store.tr("none")).tag("")
                        ForEach(availableFolders, id: \.self) { f in
                            Text(f).tag(f)
                        }
                    }
                }

                if activeTab == 0 {
                    Section(store.tr("cover")) {
                        Toggle("表紙をつける", isOn: $hasCover)
                        if hasCover {
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 72))], spacing: 12) {
                                ForEach(CoverTemplate.allCases) { cover in
                                    VStack(spacing: 4) {
                                        RoundedRectangle(cornerRadius: 8)
                                            .fill(cover.primaryColor)
                                            .frame(height: 82)
                                            .overlay(
                                                RoundedRectangle(cornerRadius: 8)
                                                    .stroke(selectedCover == cover ? Color.accentColor : Color.clear, lineWidth: 3)
                                            )
                                        Text(cover.labelJa).font(.caption2).lineLimit(1)
                                    }
                                    .onTapGesture { selectedCover = cover }
                                }
                            }
                            .padding(.vertical, 6)
                        }
                    }
                } else {
                    Section(store.tr("paper")) {
                        Picker(store.tr("size"), selection: $paperSize) {
                            ForEach(PaperSize.allCases) { s in Text(s.label).tag(s) }
                        }
                        Picker("向き", selection: $orientation) {
                            Text("縦").tag(PaperOrientation.PORTRAIT)
                            Text("横").tag(PaperOrientation.LANDSCAPE)
                        }
                        .pickerStyle(.segmented)
                        Picker("罫線・テンプレート", selection: $template) {
                            ForEach(PaperTemplate.allCases) { t in Text(t.labelJa).tag(t) }
                        }
                        Picker(store.tr("color"), selection: $bgColor) {
                            ForEach(PaperBackgroundColor.allCases) { c in Text(c.labelJa).tag(c) }
                        }
                    }
                }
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
                            cover: hasCover ? selectedCover : nil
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
        }
    }
}
