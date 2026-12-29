import Foundation

/// Textes du journal des coupures du direct (Réglages > Lecteur > Coupures du direct). Jamais d'adresse : celles des
/// flux contiennent l'identifiant et le mot de passe.
enum CutJournal {
    static let limit = 10

    /// Domaine et code de l'erreur, sans sa description (elle peut citer l'adresse).
    static func text(_ error: Error?) -> String? {
        guard let error = error as NSError? else { return nil }
        let cause = (error.userInfo[NSUnderlyingErrorKey] as? NSError).map { " ← \($0.domain) \($0.code)" } ?? ""
        return "\(error.domain) \(error.code)\(cause)"
    }

    /// HTTP 509 : une autre lecture a pris la connexion de l'abonnement (mesuré le 29/12 chez le fournisseur).
    static func usedElsewhere(comment: String?) -> Bool { comment?.contains("HTTP 509") == true }

    /// Dernière ligne du journal HLS d'Apple ; tout mot contenant « / » est retiré du commentaire.
    static func text(domain: String, status: Int, comment: String?) -> String {
        let words = (comment ?? "").split(separator: " ").filter { !$0.contains("/") }.joined(separator: " ")
        return "\(domain) \(status)" + (words.isEmpty ? "" : " (\(words))")
    }
}
