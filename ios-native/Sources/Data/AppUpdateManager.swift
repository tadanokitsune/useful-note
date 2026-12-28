import Foundation
import UIKit

struct AppUpdateInfo: Equatable {
    let currentVersionName: String
    let currentVersionCode: Int
    let latestVersionName: String
    let latestVersionCode: Int
    let hasUpdate: Bool
    let ipaDownloadUrl: String?
    let releasePageUrl: String
    let errorMessage: String?
}

/// Checks GitHub Releases (`tadanokitsune/useful-note`) for newer iOS IPA builds.
/// Active only when compiled with ENABLE_SELF_UPDATE (disabled in AppStore builds).
final class AppUpdateManager {
    static let shared = AppUpdateManager()
    private let releaseApiUrl = "https://api.github.com/repos/tadanokitsune/useful-note/releases/latest"
    private let releaseWebUrl = "https://github.com/tadanokitsune/useful-note/releases/latest"

    var isSelfUpdateEnabled: Bool {
        #if ENABLE_SELF_UPDATE
        return true
        #else
        return false
        #endif
    }

    var currentVersionName: String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0.1"
    }

    var currentVersionCode: Int {
        Int((Bundle.main.infoDictionary?["CFBundleVersion"] as? String) ?? "1") ?? 1
    }

    func checkForUpdate() async -> AppUpdateInfo {
        guard isSelfUpdateEnabled else {
            return AppUpdateInfo(
                currentVersionName: currentVersionName,
                currentVersionCode: currentVersionCode,
                latestVersionName: currentVersionName,
                latestVersionCode: currentVersionCode,
                hasUpdate: false,
                ipaDownloadUrl: nil,
                releasePageUrl: releaseWebUrl,
                errorMessage: nil
            )
        }

        guard let url = URL(string: releaseApiUrl) else {
            return AppUpdateInfo(
                currentVersionName: currentVersionName,
                currentVersionCode: currentVersionCode,
                latestVersionName: currentVersionName,
                latestVersionCode: currentVersionCode,
                hasUpdate: false,
                ipaDownloadUrl: nil,
                releasePageUrl: releaseWebUrl,
                errorMessage: "URLエラー"
            )
        }

        var req = URLRequest(url: url)
        req.timeoutInterval = 12
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        req.setValue("UfulNote-iOS", forHTTPHeaderField: "User-Agent")

        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode),
                  let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                return AppUpdateInfo(
                    currentVersionName: currentVersionName,
                    currentVersionCode: currentVersionCode,
                    latestVersionName: currentVersionName,
                    latestVersionCode: currentVersionCode,
                    hasUpdate: false,
                    ipaDownloadUrl: nil,
                    releasePageUrl: releaseWebUrl,
                    errorMessage: "更新情報の取得に失敗しました"
                )
            }

            let body = (obj["body"] as? String) ?? ""
            let title = (obj["name"] as? String) ?? ""
            let htmlUrl = (obj["html_url"] as? String) ?? releaseWebUrl

            var latestCode = currentVersionCode
            if let range = body.range(of: #"VERSION_CODE:(\d+)"#, options: .regularExpression) {
                let numStr = body[range].replacingOccurrences(of: "VERSION_CODE:", with: "")
                if let parsed = Int(numStr) { latestCode = parsed }
            }

            let latestName = title.isEmpty ? "1.0.\(latestCode)" : title.replacingOccurrences(of: "UfulNote v", with: "")
            let assets = (obj["assets"] as? [[String: Any]]) ?? []
            let ipaAsset = assets.first { (($0["name"] as? String) ?? "").lowercased().hasSuffix(".ipa") }
            let ipaUrl = ipaAsset?["browser_download_url"] as? String

            return AppUpdateInfo(
                currentVersionName: currentVersionName,
                currentVersionCode: currentVersionCode,
                latestVersionName: latestName,
                latestVersionCode: latestCode,
                hasUpdate: latestCode > currentVersionCode && ipaUrl != nil,
                ipaDownloadUrl: ipaUrl,
                releasePageUrl: htmlUrl,
                errorMessage: nil
            )
        } catch {
            return AppUpdateInfo(
                currentVersionName: currentVersionName,
                currentVersionCode: currentVersionCode,
                latestVersionName: currentVersionName,
                latestVersionCode: currentVersionCode,
                hasUpdate: false,
                ipaDownloadUrl: nil,
                releasePageUrl: releaseWebUrl,
                errorMessage: error.localizedDescription
            )
        }
    }

    /// Opens SideStore / AltStore 1-tap install URL if installed, otherwise opens Safari download URL.
    @MainActor
    func openUpdateInstall(ipaUrl: String) {
        let encoded = ipaUrl.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ipaUrl
        let candidates = [
            URL(string: "sidestore://install?url=\(encoded)"),
            URL(string: "altstore://install?url=\(encoded)"),
            URL(string: ipaUrl)
        ].compactMap { $0 }

        for u in candidates {
            if u.scheme == "https" || UIApplication.shared.canOpenURL(u) {
                UIApplication.shared.open(u)
                return
            }
        }
    }
}
