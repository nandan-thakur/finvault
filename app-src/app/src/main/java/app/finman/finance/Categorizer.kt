package app.finman.finance

/**
 * Simple keyword categorizer for Indian spending patterns.
 * Credits are always "Income"; debits match keyword rules, else "Other".
 */
object Categorizer {
    const val INCOME = "Income"
    const val OTHER = "Other"

    private val RULES: List<Pair<String, List<String>>> = listOf(
        "Food & Dining" to listOf(
            "swiggy", "zomato", "dominos", "pizzahut", "pizza", "restaurant",
            "cafe", "coffee", "biryani", "bakery", "food", "eats", "dine",
            "mcdonald", "kfc", "burger", "faasos", "behrouz",
        ),
        "Travel" to listOf(
            "uber", "ola", "irctc", "indigo", "air india", "vistara",
            "akasa", "spicejet", "makemytrip", "goibibo", "easemytrip",
            "yatra", "redbus", "fastag", "metro", "cab",
        ),
        "Fuel" to listOf("hpcl", "bpcl", "iocl", "petrol", "diesel", "fuel", "shell"),
        "Shopping" to listOf(
            "amazon", "flipkart", "myntra", "ajio", "meesho", "reliance",
            "dmart", "bigbasket", "blinkit", "zepto", "swiggy instamart",
            "shopping", "mall", "lifestyle", "decathlon", "ikea",
        ),
        "Bills & Utilities" to listOf(
            "bescom", "electricity", "bsnl", "airtel", "jio", "vi ",
            "vodafone", "broadband", "act fibernet", "gas", "indane",
            "water", "maintenance", "dth", "tata play", "dish",
        ),
        "Entertainment" to listOf(
            "netflix", "hotstar", "prime video", "primevideo", "spotify",
            "youtube", "pvr", "inox", "bookmyshow", "cinema", "movie",
        ),
        "Health" to listOf(
            "apollo", "pharmacy", "medplus", "1mg", "pharmeasy",
            "hospital", "clinic", "doctor", "diagnostic", "lal path",
        ),
        "Investments" to listOf(
            "zerodha", "groww", "upstox", "sip", "mutual fund", "mf ",
            "nps", "ppf", "demat",
        ),
        "Cash" to listOf("atm", "cash withdrawal", "cash wd"),
        "Transfer" to listOf(
            "own account", "self transfer", "fund transfer", "imps/",
            "to self", "own a/c",
        ),
    )

    fun categorize(description: String, amountPaise: Long): String {
        if (amountPaise > 0) return INCOME
        val d = " $description ".lowercase()
        for ((category, keywords) in RULES) {
            if (keywords.any { it in d }) return category
        }
        return OTHER
    }
}
