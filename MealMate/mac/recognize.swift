import Foundation
import Vision
import Darwin

// Only the parent process reads this private pipe. No image or transcript files.
guard ProcessInfo.processInfo.environment["MEALMATE_PIPE"] == "1", isatty(STDOUT_FILENO) == 0 else { exit(1) }
let input = FileHandle.standardInput.readDataToEndOfFile()
guard !input.isEmpty else { exit(1) }
let request = VNRecognizeTextRequest()
request.recognitionLevel = .accurate
request.recognitionLanguages = ["zh-Hans", "en-US"]
request.usesLanguageCorrection = false
do {
    try VNImageRequestHandler(data: input, options: [:]).perform([request])
    let hits = (request.results ?? []).sorted { $0.boundingBox.midY > $1.boundingBox.midY }
    // Group horizontally separated labels and prices on the same line.
    var rows: [[VNRecognizedTextObservation]] = []
    for hit in hits {
        if let first = rows.last?.first,
           abs(first.boundingBox.midY - hit.boundingBox.midY) <
               0.48 * max(first.boundingBox.height, hit.boundingBox.height) {
            let i = rows.count - 1
            rows[i].append(hit)
        } else {
            rows.append([hit])
        }
    }
    for row in rows {
        let ordered = row.sorted { $0.boundingBox.minX < $1.boundingBox.minX }
        let parts = ordered.compactMap { $0.topCandidates(1).first?.string }
        print(parts.joined(separator: " "))
    }
} catch {
    exit(2)
}
