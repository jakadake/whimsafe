// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI
import UniformTypeIdentifiers
import WhimSafeCore

private struct WhimSafeBackupDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.data] }
    var data: Data

    init(data: Data) {
        self.data = data
    }

    init(configuration: ReadConfiguration) throws {
        guard let contents = configuration.file.regularFileContents else {
            throw CocoaError(.fileReadCorruptFile)
        }
        self.data = contents
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

struct VaultProfileSheet: View {
    @EnvironmentObject private var appState: WhimSafeAppState
    @Environment(\.dismiss) private var dismiss

    // Export state
    @State private var exportPassphrase: String = ""
    @State private var exportDocument: WhimSafeBackupDocument?
    @State private var showExporter: Bool = false

    // Import & Intelligent Merge state
    @State private var showImporter: Bool = false
    @State private var pendingImportData: Data?
    @State private var importPassphrase: String = ""
    @State private var decodedIncoming: SharedVaultSnapshot?
    @State private var restoreMode: SharedVaultRestoreMode = .intelligentMerge
    @State private var conflictPolicy: SharedVaultMergeConflictPolicy = .preferNewerOrLocal

    // CSV import state
    @State private var csvInput: String = ""
    @State private var csvPreview: (SharedParsedStatementResult, SharedReconciliationPlan)?

    // Reset & feedback
    @State private var showResetConfirm: Bool = false
    @State private var feedbackText: String?
    @State private var feedbackIsError: Bool = false

    var body: some View {
        let proof = appState.vaultChecksumProof
        let resetPreview = appState.cycleResetPreview

        NavigationStack {
            Form {
                if let msg = feedbackText ?? appState.lastVaultMessage {
                    Section {
                        Text(msg)
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(feedbackIsError ? WhimSafeTheme.coralDanger : WhimSafeTheme.electricCyan)
                    }
                }

                // Zero-Data Vault Integrity Proof
                Section("Zero-Data Vault Integrity Checksum") {
                    LabeledContent("Schema Version", value: "v\(proof.schemaVersion)")
                    LabeledContent("Total Records", value: "\(proof.totalRecordCount)")
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Canonical SHA-256 Digest (PII-Free)")
                            .font(.caption)
                            .foregroundStyle(WhimSafeTheme.mutedSlate)
                        Text(proof.vaultSha256Hex)
                            .font(.system(.caption2, design: .monospaced))
                            .textSelection(.enabled)
                    }
                }

                // Encrypted Offline .whimsafe Export
                Section("Export Encrypted Backup (.whimsafe)") {
                    SecureField("Passphrase (12+ characters)", text: $exportPassphrase)
                        .textContentType(.newPassword)
                    Button {
                        handleExport()
                    } label: {
                        Label("Export .whimsafe Archive", systemImage: "square.and.arrow.up")
                    }
                }

                // Encrypted Offline .whimsafe Import & Intelligent Merge Preview
                Section("Restore or Merge .whimsafe Backup") {
                    Button {
                        showImporter = true
                    } label: {
                        Label("Choose .whimsafe File", systemImage: "square.and.arrow.down")
                    }

                    if pendingImportData != nil && decodedIncoming == nil {
                        SecureField("Backup passphrase", text: $importPassphrase)
                            .textContentType(.password)
                        Button("Decrypt & Preview") {
                            handleDecryptPendingImport()
                        }
                        .tint(WhimSafeTheme.electricCyan)
                    }

                    if let incoming = decodedIncoming {
                        let mergePlan = appState.previewMerge(incoming: incoming, policy: conflictPolicy)
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Backup Ready: \(incoming.recordCountsSummary())")
                                .font(.caption.weight(.semibold))

                            Picker("Restore Mode", selection: $restoreMode) {
                                Text("Intelligent Merge").tag(SharedVaultRestoreMode.intelligentMerge)
                                Text("Replace Vault").tag(SharedVaultRestoreMode.replaceAll)
                            }
                            .pickerStyle(.segmented)

                            if restoreMode == .intelligentMerge {
                                Picker("Conflict Policy", selection: $conflictPolicy) {
                                    Text("Keep Current / Newer").tag(SharedVaultMergeConflictPolicy.preferNewerOrLocal)
                                    Text("Prefer Backup").tag(SharedVaultMergeConflictPolicy.preferBackup)
                                }
                                Text(mergePlan.summaryLine())
                                    .font(.caption.bold())
                                    .foregroundStyle(WhimSafeTheme.electricCyan)
                                Text(mergePlan.detailedBreakdownLine())
                                    .font(.caption2)
                                    .foregroundStyle(WhimSafeTheme.mutedSlate)
                                Text(mergePlan.settingsResolutionSummary)
                                    .font(.caption2)
                                    .foregroundStyle(WhimSafeTheme.mutedSlate)
                                ForEach(mergePlan.conflictHighlights, id: \.self) { line in
                                    Text("• \(line)")
                                        .font(.caption2)
                                        .foregroundStyle(WhimSafeTheme.amberCaution)
                                }
                            }

                            HStack {
                                Button("Confirm Restore") {
                                    appState.commitRestore(incoming: incoming, mode: restoreMode, policy: conflictPolicy)
                                    setFeedback(appState.lastVaultMessage ?? "Restore complete.", isError: false)
                                    clearImportState()
                                }
                                .buttonStyle(.borderedProminent)
                                .tint(WhimSafeTheme.electricCyan)
                                .foregroundStyle(WhimSafeTheme.midnightInk)

                                Button("Cancel", role: .cancel) {
                                    clearImportState()
                                }
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }

                // One-Tap Monthly Cycle Reset
                Section("Monthly Cycle Reset") {
                    Text("\(resetPreview.paidBillsToReset) bills • \(resetPreview.paidDebtsToReset) debts • \(resetPreview.budgetsWithSpendToReset) budgets • \(resetPreview.goalsWithCycleContribToReset) goals will reset.")
                        .font(.caption)
                    Text("Projected Whim delta: \(WhimSafeCurrency.format(cents: resetPreview.whimBalanceDeltaCents, masked: appState.privacyMasked))")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(resetPreview.whimBalanceDeltaCents < 0 ? WhimSafeTheme.amberCaution : WhimSafeTheme.midnightInk)
                    Button("Start New Month / Reset Cycle", role: .destructive) {
                        showResetConfirm = true
                    }
                    .disabled(!resetPreview.hasChanges)
                }

                // CSV Statement Import & Reconciliation Preview
                Section("CSV Statement Import & Reconciliation") {
                    TextEditor(text: $csvInput)
                        .frame(minHeight: 88)
                        .font(.system(.caption, design: .monospaced))
                    HStack {
                        Button("Load Sample CSV") {
                            csvInput = [
                                "Date,Description,Amount",
                                "2026-12-20,SQ *Corner Cafe #104,-6.75",
                                "2026-12-21,Trader Joe's,-84.20",
                                "2026-12-22,StreamBox,-15.99"
                            ].joined(separator: "\n")
                        }
                        Spacer()
                        Button("Preview Import") {
                            let targetAccountId = appState.accounts.first?.id ?? 1
                            csvPreview = appState.previewCsvImport(rawCsv: csvInput, accountId: targetAccountId)
                        }
                        .disabled(csvInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }

                    if let (parsed, plan) = csvPreview {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Parsed \(parsed.transactions.count) rows • \(plan.newTransactions.count) new • \(plan.exactDuplicatesSkipped) duplicates skipped • \(plan.whimMatches.count) Whim matches")
                                .font(.caption.weight(.semibold))
                            Button("Import Transactions") {
                                appState.commitCsvImport(plan: plan)
                                setFeedback(appState.lastVaultMessage ?? "CSV imported.", isError: false)
                                csvPreview = nil
                                csvInput = ""
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(WhimSafeTheme.electricCyan)
                            .foregroundStyle(WhimSafeTheme.midnightInk)
                        }
                    }
                }
            }
            .navigationTitle("Vault & Profile")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
            .fileExporter(
                isPresented: $showExporter,
                document: exportDocument,
                contentType: .data,
                defaultFilename: "whimsafe-backup.whimsafe"
            ) { result in
                switch result {
                case .success:
                    exportPassphrase = ""
                    setFeedback("Encrypted .whimsafe backup exported.", isError: false)
                case .failure(let error):
                    setFeedback("Export failed: \(error.localizedDescription)", isError: true)
                }
            }
            .fileImporter(
                isPresented: $showImporter,
                allowedContentTypes: [.data],
                allowsMultipleSelection: false
            ) { result in
                switch result {
                case .success(let urls):
                    guard let url = urls.first else { return }
                    let secured = url.startAccessingSecurityScopedResource()
                    defer { if secured { url.stopAccessingSecurityScopedResource() } }
                    do {
                        pendingImportData = try Data(contentsOf: url)
                        decodedIncoming = nil
                        importPassphrase = ""
                        setFeedback("File loaded. Enter backup passphrase to decrypt.", isError: false)
                    } catch {
                        setFeedback("Could not read file: \(error.localizedDescription)", isError: true)
                    }
                case .failure(let error):
                    setFeedback("File selection failed: \(error.localizedDescription)", isError: true)
                }
            }
            .confirmationDialog(
                "Reset Monthly Cycle?",
                isPresented: $showResetConfirm,
                titleVisibility: .visible
            ) {
                Button("Reset Cycle Now", role: .destructive) {
                    appState.applyMonthlyCycleReset()
                    setFeedback("Monthly cycle reset complete.", isError: false)
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("Paid flags on bills/debts, monthly budget spend, and cycle goal contributions will reset. Balances and transaction history are untouched.")
            }
        }
    }

    private func handleExport() {
        let chars = exportPassphrase.toKotlinCharArray()
        if let validationError = VaultBackupCrypto.shared.validatePassphrase(passphrase: chars) {
            setFeedback(validationError, isError: true)
            return
        }
        do {
            let data = try appState.exportEncryptedBackup(passphrase: exportPassphrase)
            exportDocument = WhimSafeBackupDocument(data: data)
            showExporter = true
        } catch {
            setFeedback("Encryption failed: \(error.localizedDescription)", isError: true)
        }
    }

    private func handleDecryptPendingImport() {
        guard let data = pendingImportData else { return }
        do {
            let snapshot = try appState.decryptBackup(data: data, passphrase: importPassphrase)
            decodedIncoming = snapshot
            restoreMode = appState.toSnapshot().totalRecordCount > 0 ? .intelligentMerge : .replaceAll
            setFeedback("Backup verified and decrypted.", isError: false)
        } catch {
            setFeedback("Decrypt failed: \(error.localizedDescription)", isError: true)
        }
    }

    private func clearImportState() {
        pendingImportData = nil
        decodedIncoming = nil
        importPassphrase = ""
    }

    private func setFeedback(_ text: String, isError: Bool) {
        feedbackText = text
        feedbackIsError = isError
    }
}
