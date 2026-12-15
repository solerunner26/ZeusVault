package com.zeusvault.core.sms

/** Expense categories, in the order the Expenses and Budgets screens list them. */
object ExpenseCategories {
    val all = listOf(
        "Groceries", "Food", "Bills", "Travel", "Shopping", "Fuel", "Health", "Entertainment", "Education",
        "Rent", "Insurance", "EMI", "Investments", "Cash", "Personal care", "Gifts and donations", "Transfers", "Income", "Other",
    )
}

/**
 * Bundled merchant table: cleaned payee keywords and UPI handles to categories. Matched on the
 * cleaned, lower-case payee; the first keyword contained in it wins, longest first.
 */
object Merchants {
    private val table: Map<String, String> = buildMap {
        fun cat(c: String, vararg keys: String) = keys.forEach { put(it, c) }
        cat("Groceries", "blinkit", "grofers", "zepto", "bigbasket", "bb now", "instamart", "dmart", "d mart", "avenue supermarts", "reliance fresh", "reliance smart", "jiomart", "more retail", "more supermarket", "spencers", "nature basket", "star bazaar", "big bazaar", "kirana", "provision", "general store", "supermarket", "milkbasket", "country delight", "dunzo", "swiggy instamart", "amazon fresh", "flipkart minutes", "bbdaily", "ratnadeep", "vishal mega mart", "osm", "fresh to home", "licious")
        cat("Food", "swiggy", "zomato", "eatsure", "dominos", "domino", "pizza hut", "mcdonald", "mc donald", "kfc", "burger king", "subway", "starbucks", "cafe coffee day", "ccd", "chaayos", "haldiram", "barbeque nation", "faasos", "behrouz", "box8", "freshmenu", "wow momo", "biryani", "restaurant", "cafe", "dhaba", "bakery", "sweets", "chai", "theobroma", "baskin", "naturals ice", "third wave", "blue tokai", "magicpin", "dineout", "eazydiner")
        cat("Travel", "uber", "ola", "olacabs", "rapido", "irctc", "indian railway", "makemytrip", "goibibo", "cleartrip", "yatra", "ixigo", "easemytrip", "redbus", "abhibus", "indigo", "interglobe", "air india", "vistara", "akasa", "spicejet", "airasia", "metro", "dmrc", "bmrcl", "mmrda", "namma metro", "fastag", "toll", "parking", "blablacar", "zoomcar", "yulu", "bounce", "oyo", "airbnb", "booking com", "agoda", "treebo", "fabhotels", "taj hotels")
        cat("Bills", "electricity", "bescom", "msedcl", "mahadiscom", "tata power", "adani electricity", "adani power", "torrent power", "bses", "tneb", "tangedco", "kseb", "cesc", "uppcl", "pgvcl", "ugvcl", "mgvcl", "dgvcl", "jvvnl", "wbsedcl", "apspdcl", "tsspdcl", "water board", "jal board", "municipal", "property tax", "gas", "indane", "hp gas", "bharat gas", "mahanagar gas", "igl", "gujarat gas", "adani gas", "jio", "reliance jio", "airtel", "bharti airtel", "vodafone", "vi ", "bsnl", "act fibernet", "hathway", "tata play", "tata sky", "dish tv", "d2h", "sun direct", "broadband", "postpaid", "recharge", "bill payment", "billdesk", "society maintenance", "maintenance", "mygate", "nobrokerhood")
        cat("Shopping", "amazon", "amzn", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tata cliq", "tatacliq", "snapdeal", "croma", "reliance digital", "vijay sales", "decathlon", "ikea", "pepperfry", "urban ladder", "lenskart", "firstcry", "shoppers stop", "lifestyle", "westside", "pantaloons", "max fashion", "zara", "h&m", "hm ", "uniqlo", "bata", "puma", "nike", "adidas", "boat", "apple india", "samsung", "mi store", "xiaomi", "oneplus", "tanishq", "caratlane", "malabar gold", "kalyan jewellers", "titan")
        cat("Fuel", "petrol", "fuel", "indian oil", "iocl", "bharat petroleum", "bpcl", "hindustan petroleum", "hpcl", "shell", "nayara", "jio-bp", "jio bp", "filling station", "service station")
        cat("Health", "apollo", "pharmeasy", "netmeds", "1mg", "tata 1mg", "medplus", "practo", "hospital", "clinic", "diagnostic", "pathology", "thyrocare", "dr lal", "lal pathlabs", "metropolis", "pharmacy", "medical", "chemist", "cult fit", "cultfit", "healthify", "max healthcare", "fortis", "manipal", "narayana")
        cat("Entertainment", "netflix", "spotify", "hotstar", "jiohotstar", "disney", "prime video", "sonyliv", "zee5", "youtube", "google play", "apple com bill", "apple services", "bookmyshow", "pvr", "inox", "cinepolis", "steam", "playstation", "xbox", "gaana", "jiosaavn", "wynk", "audible", "kindle")
        cat("Education", "school", "college", "university", "tuition", "byjus", "byju", "unacademy", "vedantu", "physicswallah", "coursera", "udemy", "upgrad", "simplilearn", "whitehat", "books", "stationery", "exam fee")
        cat("Rent", "rent", "nobroker", "housing com", "magicbricks", "nestaway", "stanza", "zolo", "landlord", "pg ")
        cat("Insurance", "lic", "life insurance", "hdfc life", "icici pru", "icici lombard", "sbi life", "sbi general", "max life", "tata aia", "bajaj allianz", "star health", "niva bupa", "care health", "acko", "digit", "policybazaar", "new india assurance", "insurance premium")
        cat("EMI", "emi", "loan", "bajaj finance", "bajaj finserv", "hdfc ltd", "home loan", "car loan", "personal loan", "nach", "ecs", "mandate")
        cat("Investments", "zerodha", "groww", "upstox", "angel one", "kuvera", "coin by zerodha", "paytm money", "mutual fund", "sip", "nps", "ppf", "smallcase", "indmoney", "icclzerodha", "clearing corp", "nse clearing", "bse")
        cat("Cash", "atm", "cash withdrawal", "cash wdl", "nfs", "withdrawn")
        cat("Personal care", "urban company", "urbanclap", "salon", "spa", "lakme", "naturals", "jawed habib", "barber", "parlour", "gym")
        cat("Gifts and donations", "donation", "temple", "trust", "charity", "give india", "ketto", "milaap", "gurudwara", "church", "masjid")
    }

    private val keysLongestFirst = table.keys.sortedByDescending { it.length }

    /** UPI handle prefixes of well-known merchants (paytm-xxxx@paytm, swiggy@icici). */
    private val upiPrefixes = mapOf(
        "swiggy" to "Food", "zomato" to "Food", "uber" to "Travel", "olacabs" to "Travel", "ola" to "Travel",
        "irctc" to "Travel", "blinkit" to "Groceries", "zepto" to "Groceries", "bigbasket" to "Groceries",
        "amazon" to "Shopping", "flipkart" to "Shopping", "myntra" to "Shopping", "netflix" to "Entertainment",
        "jio" to "Bills", "airtel" to "Bills", "bescom" to "Bills", "lic" to "Insurance",
    )

    fun categorise(cleanPayee: String): String? {
        val p = " ${cleanPayee.lowercase().replace(Regex("[^a-z0-9&@ ]"), " ").replace(Regex("\\s+"), " ").trim()} "
        if ('@' in p) {
            val handle = p.trim().substringBefore('@')
            upiPrefixes.entries.firstOrNull { handle.startsWith(it.key) }?.let { return it.value }
        }
        for (k in keysLongestFirst) {
            val key = k.trimEnd()
            val needle = if (k.endsWith(" ")) " $key " else key
            if (key.length <= 3) {
                if (Regex("\\b${Regex.escape(key)}\\b").containsMatchIn(p)) return table[k]
            } else if (p.contains(needle)) return table[k]
        }
        return null
    }

    val size get() = table.size
}
