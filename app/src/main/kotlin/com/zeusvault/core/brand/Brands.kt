package com.zeusvault.core.brand

import kotlin.math.abs

enum class BrandKind { BANK, NETWORK, INSURER, FUND_HOUSE, BROKER, SERVICE, PAY_APP, MERCHANT }

/**
 * One bundled brand: drawn as a tile in its own colour (the designs' stand-in for the logo pack),
 * matched by aliases, and tied to SMS sender IDs and bank-owned UPI handles. Nothing is fetched.
 */
data class Brand(
    val key: String,
    val name: String,
    val short: String,
    val bg: Long,
    val fg: Long = 0xFFFFFFFF,
    val kind: BrandKind,
    val aliases: List<String> = emptyList(),
    val senders: List<String> = emptyList(),
    val upiHandles: List<String> = emptyList(),
    val packageName: String? = null,
    val domains: List<String> = emptyList(),
)

data class Monogram(val text: String, val bg: Long, val fg: Long = 0xFFFFFFFF)

object Brands {
    private fun bank(key: String, name: String, short: String, bg: Long, aliases: List<String>, senders: List<String>, upi: List<String> = emptyList(), fg: Long = 0xFFFFFFFF, pkg: String? = null, domains: List<String> = emptyList()) =
        Brand(key, name, short, bg, fg, BrandKind.BANK, aliases, senders, upi, pkg, domains)

    val all: List<Brand> = listOf(
        bank("sbi", "State Bank of India", "SBI", 0xFF1A5EAB, listOf("sbi", "state bank", "state bank of india", "sbi bank", "yono"), listOf("SBIINB", "SBIPSG", "ATMSBI", "SBIBNK", "SBICRD", "CBSSBI", "SBMSMS", "SBIUPI"), listOf("sbi"), pkg = "com.sbi.lotusintouch", domains = listOf("onlinesbi.sbi", "sbi.co.in")),
        bank("hdfc", "HDFC Bank", "HDFC", 0xFF004C8F, listOf("hdfc", "hdfc bank", "hdfcbank"), listOf("HDFCBK", "HDFCBN", "HDFCCC"), listOf("hdfcbank"), pkg = "com.snapwork.hdfc", domains = listOf("hdfcbank.com", "netbanking.hdfcbank.com")),
        bank("icici", "ICICI Bank", "ICICI", 0xFFE35205, listOf("icici", "icici bank", "icicibank"), listOf("ICICIB", "ICICIT", "ICICIO"), listOf("icici"), pkg = "com.csam.icici.bank.imobile", domains = listOf("icicibank.com")),
        bank("axis", "Axis Bank", "AXIS", 0xFF97144D, listOf("axis", "axis bank", "uti bank"), listOf("AXISBK", "AXISCC", "AXISMR"), listOf("axisbank", "axl"), pkg = "com.axis.mobile", domains = listOf("axisbank.com")),
        bank("kotak", "Kotak Mahindra Bank", "KOTAK", 0xFFED1C24, listOf("kotak", "kotak mahindra", "kotak bank"), listOf("KOTAKB", "KMBANK", "KOTAK"), listOf("kotak", "kmbl"), domains = listOf("kotak.com")),
        bank("rbl", "RBL Bank", "RBL", 0xFFB5121B, listOf("rbl", "rbl bank", "ratnakar bank"), listOf("RBLBNK", "RBLCRD", "RBLBANK"), listOf("rbl"), domains = listOf("rblbank.com")),
        bank("pnb", "Punjab National Bank", "PNB", 0xFFA20A3A, listOf("pnb", "punjab national bank"), listOf("PNBSMS", "PUNBNK"), listOf("pnb"), domains = listOf("pnbindia.in")),
        bank("bob", "Bank of Baroda", "BOB", 0xFFF26522, listOf("bob", "bank of baroda", "baroda"), listOf("BOBTXN", "BOBSMS", "BARODA"), listOf("barodampay"), domains = listOf("bankofbaroda.in")),
        bank("canara", "Canara Bank", "CAN", 0xFF0072BC, listOf("canara", "canara bank"), listOf("CANBNK", "CNRBNK"), listOf("cnrb"), domains = listOf("canarabank.com")),
        bank("union", "Union Bank of India", "UBI", 0xFFE31E24, listOf("union bank", "union bank of india", "ubi"), listOf("UBOIIN", "UNIONB"), listOf("unionbank"), domains = listOf("unionbankofindia.co.in")),
        bank("boi", "Bank of India", "BOI", 0xFFF47920, listOf("bank of india", "boi"), listOf("BOIIND", "BOISMS"), listOf("boi"), domains = listOf("bankofindia.co.in")),
        bank("indian", "Indian Bank", "IB", 0xFF1D4F91, listOf("indian bank"), listOf("INDBNK", "INDIAN"), listOf("indianbank"), domains = listOf("indianbank.in")),
        bank("iob", "Indian Overseas Bank", "IOB", 0xFF0055A5, listOf("iob", "indian overseas bank"), listOf("IOBCHN", "IOBBNK"), listOf("iob"), domains = listOf("iob.in")),
        bank("central", "Central Bank of India", "CBI", 0xFFDA251D, listOf("central bank", "central bank of india"), listOf("CBOI", "CENTBK"), listOf("centralbank"), domains = listOf("centralbankofindia.co.in")),
        bank("idbi", "IDBI Bank", "IDBI", 0xFF00836C, listOf("idbi", "idbi bank"), listOf("IDBIBK", "IDBIBN"), listOf("idbi"), domains = listOf("idbibank.in")),
        bank("yes", "Yes Bank", "YES", 0xFF00518F, listOf("yes bank", "yesbank"), listOf("YESBNK", "YESBK"), listOf("yesbank", "yespay"), domains = listOf("yesbank.in")),
        bank("indusind", "IndusInd Bank", "INDUS", 0xFF8C1D40, listOf("indusind", "indusind bank"), listOf("INDUSB", "INDUSL"), listOf("indus"), domains = listOf("indusind.com")),
        bank("idfc", "IDFC FIRST Bank", "IDFC", 0xFF9C1D26, listOf("idfc", "idfc first", "idfc first bank"), listOf("IDFCFB", "IDFCBK"), listOf("idfcbank", "idfcfirst"), domains = listOf("idfcfirstbank.com")),
        bank("federal", "Federal Bank", "FED", 0xFF1D3F8F, listOf("federal", "federal bank"), listOf("FEDBNK", "FEDFIB"), listOf("federal"), domains = listOf("federalbank.co.in")),
        bank("sib", "South Indian Bank", "SIB", 0xFFC8102E, listOf("south indian bank", "sib"), listOf("SIBSMS", "SIBANK"), listOf("sib"), domains = listOf("southindianbank.com")),
        bank("au", "AU Small Finance Bank", "AU", 0xFF6D2077, listOf("au bank", "au small finance", "au small finance bank"), listOf("AUBANK", "AUSFBL"), listOf("aubank"), domains = listOf("aubank.in")),
        bank("bandhan", "Bandhan Bank", "BDN", 0xFFED1C24, listOf("bandhan", "bandhan bank"), listOf("BDNSMS", "BANDHN"), listOf("bandhan"), domains = listOf("bandhanbank.com")),
        bank("dcb", "DCB Bank", "DCB", 0xFF0E4C92, listOf("dcb", "dcb bank"), listOf("DCBBNK", "DCBANK"), domains = listOf("dcbbank.com")),
        bank("karnataka", "Karnataka Bank", "KBL", 0xFFA6192E, listOf("karnataka bank", "kbl"), listOf("KBLBNK", "KTKBNK"), listOf("kbl"), domains = listOf("karnatakabank.com")),
        bank("kvb", "Karur Vysya Bank", "KVB", 0xFF006B3F, listOf("karur vysya", "kvb"), listOf("KVBANK", "KVBSMS"), listOf("kvb"), domains = listOf("kvb.co.in")),
        bank("cub", "City Union Bank", "CUB", 0xFF004990, listOf("city union bank", "cub"), listOf("CUBANK", "CUBSMS"), domains = listOf("cityunionbank.com")),
        bank("tmb", "Tamilnad Mercantile Bank", "TMB", 0xFF0A4D8C, listOf("tamilnad mercantile", "tmb"), listOf("TMBANK", "TMBSMS"), domains = listOf("tmb.in")),
        bank("uco", "UCO Bank", "UCO", 0xFF1C4E9C, listOf("uco", "uco bank"), listOf("UCOBNK", "UCOBAN"), listOf("uco"), domains = listOf("ucobank.com")),
        bank("bom", "Bank of Maharashtra", "BOM", 0xFF0B2F87, listOf("bank of maharashtra", "mahabank"), listOf("MAHABK", "BOMSMS"), listOf("mahb"), domains = listOf("bankofmaharashtra.in")),
        bank("psb", "Punjab & Sind Bank", "PSB", 0xFF006A4E, listOf("punjab and sind", "punjab & sind bank", "psb"), listOf("PSBANK", "PSBSMS"), listOf("psb"), domains = listOf("punjabandsindbank.co.in")),
        bank("jk", "J&K Bank", "JKB", 0xFFC8102E, listOf("j&k bank", "jammu and kashmir bank"), listOf("JKBANK", "JKBSMS"), listOf("jkb"), domains = listOf("jkbank.com")),
        bank("ippb", "India Post Payments Bank", "IPPB", 0xFFE31E24, listOf("ippb", "india post payments bank"), listOf("IPPBNK", "IPPBMS"), listOf("postbank"), domains = listOf("ippbonline.com")),
        bank("post", "India Post", "PO", 0xFFE31E24, listOf("post office", "india post", "po"), listOf("INDPST", "DOPBNK")),
        bank("paytm_bank", "Paytm Payments Bank", "PPBL", 0xFF00B9F1, listOf("paytm payments bank", "ppbl"), listOf("PYTMBK", "PAYTMB"), listOf("paytm", "ptyes", "ptaxis", "pthdfc", "ptsbi")),
        bank("airtel_bank", "Airtel Payments Bank", "APB", 0xFFE40000, listOf("airtel payments bank", "airtel bank"), listOf("AIRBNK", "APBANK"), listOf("airtel")),
        bank("fino", "Fino Payments Bank", "FINO", 0xFF2E3192, listOf("fino", "fino payments bank"), listOf("FINOBK", "FINOPB"), listOf("fino")),
        bank("equitas", "Equitas Small Finance Bank", "EQ", 0xFF2C3E91, listOf("equitas"), listOf("EQUTAS", "EQSFBL"), listOf("equitas")),
        bank("ujjivan", "Ujjivan Small Finance Bank", "UJ", 0xFF00539B, listOf("ujjivan"), listOf("UJJIVN", "UJVNSF"), listOf("ujjivan")),
        bank("standard_chartered", "Standard Chartered", "SC", 0xFF0072AA, listOf("standard chartered", "stanchart", "sc bank"), listOf("SCBANK", "STANCB"), listOf("sc")),
        bank("hsbc", "HSBC", "HSBC", 0xFFDB0011, listOf("hsbc", "hsbc bank"), listOf("HSBCIN", "HSBCBK"), listOf("hsbc")),
        bank("citi", "Citibank", "CITI", 0xFF003B70, listOf("citi", "citibank"), listOf("CITIBK", "CITIBA"), listOf("citi")),
        bank("dbs", "DBS Bank", "DBS", 0xFFE31E24, listOf("dbs", "digibank", "dbs bank"), listOf("DBSBNK", "DIGIBK"), listOf("dbs")),
        bank("sbm", "SBM Bank India", "SBM", 0xFF00467F, listOf("sbm bank"), listOf("SBMBNK")),
        bank("saraswat", "Saraswat Bank", "SRS", 0xFF00599C, listOf("saraswat"), listOf("SARASW", "SRSWTB")),
        bank("cosmos", "Cosmos Bank", "COS", 0xFF1F4E9D, listOf("cosmos bank"), listOf("COSMOS")),
        bank("amex_bank", "American Express", "AMEX", 0xFF006FCF, listOf("amex", "american express"), listOf("AMEXIN", "AMEXCC")),
        bank("onecard", "OneCard", "ONE", 0xFF111111, listOf("onecard", "one card"), listOf("ONECRD", "OCARDS")),
        bank("slice", "slice", "SLC", 0xFF6D2EE0, listOf("slice", "slice card"), listOf("SLICEIT", "SLCEIT")),
        bank("bajaj", "Bajaj Finserv", "BAJAJ", 0xFF0072BC, listOf("bajaj", "bajaj finserv", "bajaj finance"), listOf("BAJAJF", "BFLTXN", "BAJFIN"), listOf("abfspay")),
        bank("lic_hfl", "LIC Housing Finance", "LICHF", 0xFF1B4F9C, listOf("lic housing", "lic hfl", "lic housing finance"), listOf("LICHFL")),
        bank("hdfc_ltd", "HDFC Home Loans", "HDFC", 0xFF004C8F, listOf("hdfc home loans", "hdfc ltd"), listOf("HDFCHL")),
        bank("tata_capital", "Tata Capital", "TATA", 0xFF1F4E9D, listOf("tata capital"), listOf("TATACP", "TCFSL")),
        bank("muthoot", "Muthoot Finance", "MUTH", 0xFFD71920, listOf("muthoot", "muthoot finance"), listOf("MUTHOT", "MUTFIN")),

        Brand("visa", "Visa", "VISA", 0xFF1A1F71, kind = BrandKind.NETWORK, aliases = listOf("visa")),
        Brand("mastercard", "Mastercard", "MC", 0xFFEB001B, kind = BrandKind.NETWORK, aliases = listOf("mastercard", "master card")),
        Brand("rupay", "RuPay", "RuPay", 0xFF0F6B3A, kind = BrandKind.NETWORK, aliases = listOf("rupay")),
        Brand("amex", "Amex", "AMEX", 0xFF006FCF, kind = BrandKind.NETWORK, aliases = listOf("american express network")),
        Brand("diners", "Diners Club", "DC", 0xFF004A97, kind = BrandKind.NETWORK, aliases = listOf("diners", "diners club")),

        Brand("lic", "LIC", "LIC", 0xFFF2C230, 0xFF1A1A1A, BrandKind.INSURER, listOf("lic", "life insurance corporation", "lic of india"), listOf("LICIND", "LICHQ", "LICIDN"), domains = listOf("licindia.in")),
        Brand("hdfc_life", "HDFC Life", "HDFC", 0xFF004C8F, kind = BrandKind.INSURER, aliases = listOf("hdfc life", "hdfc standard life"), senders = listOf("HDFCLI")),
        Brand("icici_pru", "ICICI Prudential Life", "IPRU", 0xFFB31B1B, kind = BrandKind.INSURER, aliases = listOf("icici prudential", "icici pru", "icici prudential life"), senders = listOf("IPRULI", "ICIPRU")),
        Brand("icici_lombard", "ICICI Lombard", "ICICI", 0xFFE35205, kind = BrandKind.INSURER, aliases = listOf("icici lombard", "icici general"), senders = listOf("ICICIL", "ILOMBD")),
        Brand("sbi_life", "SBI Life", "SBI", 0xFF1A5EAB, kind = BrandKind.INSURER, aliases = listOf("sbi life"), senders = listOf("SBILIF")),
        Brand("sbi_general", "SBI General", "SBI", 0xFF1A5EAB, kind = BrandKind.INSURER, aliases = listOf("sbi general"), senders = listOf("SBIGEN")),
        Brand("max_life", "Axis Max Life", "MAX", 0xFF003A70, kind = BrandKind.INSURER, aliases = listOf("max life", "axis max life"), senders = listOf("MAXLIF")),
        Brand("tata_aia", "Tata AIA Life", "TATA", 0xFF1F4E9D, kind = BrandKind.INSURER, aliases = listOf("tata aia"), senders = listOf("TATAIA")),
        Brand("bajaj_allianz", "Bajaj Allianz", "BAJAJ", 0xFF0072BC, kind = BrandKind.INSURER, aliases = listOf("bajaj allianz", "bajaj general"), senders = listOf("BAJAJA", "BALICL")),
        Brand("star_health", "Star Health", "STAR", 0xFF0055A5, kind = BrandKind.INSURER, aliases = listOf("star health", "star health insurance", "star"), senders = listOf("STARHI", "STRHLT")),
        Brand("niva_bupa", "Niva Bupa", "NIVA", 0xFF00A3E0, kind = BrandKind.INSURER, aliases = listOf("niva bupa", "max bupa"), senders = listOf("NIVABU")),
        Brand("care_health", "Care Health", "CARE", 0xFF00A651, kind = BrandKind.INSURER, aliases = listOf("care health", "religare health"), senders = listOf("CAREHI")),
        Brand("new_india", "New India Assurance", "NIA", 0xFF0C4DA2, kind = BrandKind.INSURER, aliases = listOf("new india", "new india assurance"), senders = listOf("NIACL")),
        Brand("united_india", "United India Insurance", "UIIC", 0xFF00539F, kind = BrandKind.INSURER, aliases = listOf("united india"), senders = listOf("UIICHO")),
        Brand("national_ins", "National Insurance", "NIC", 0xFF1C3F94, kind = BrandKind.INSURER, aliases = listOf("national insurance"), senders = listOf("NICLTD")),
        Brand("oriental", "Oriental Insurance", "OIC", 0xFFC8102E, kind = BrandKind.INSURER, aliases = listOf("oriental insurance"), senders = listOf("ORINSU")),
        Brand("hdfc_ergo", "HDFC ERGO", "ERGO", 0xFFE31837, kind = BrandKind.INSURER, aliases = listOf("hdfc ergo"), senders = listOf("HDFCEG")),
        Brand("acko", "Acko", "ACKO", 0xFF582CDB, kind = BrandKind.INSURER, aliases = listOf("acko"), senders = listOf("ACKOIN")),
        Brand("digit", "Go Digit", "DIGIT", 0xFFFFD400, 0xFF111111, BrandKind.INSURER, listOf("digit", "go digit"), listOf("GODIGI")),
        Brand("tata_aig", "Tata AIG", "TATA", 0xFF1F4E9D, kind = BrandKind.INSURER, aliases = listOf("tata aig"), senders = listOf("TATAIG")),
        Brand("kotak_life", "Kotak Life", "KOTAK", 0xFFED1C24, kind = BrandKind.INSURER, aliases = listOf("kotak life")),
        Brand("aditya_birla_health", "Aditya Birla Health", "ABH", 0xFFC31F33, kind = BrandKind.INSURER, aliases = listOf("aditya birla health", "activ health")),

        Brand("axis_mf", "Axis Mutual Fund", "AXIS", 0xFF97144D, kind = BrandKind.FUND_HOUSE, aliases = listOf("axis mutual fund", "axis mf", "axis amc")),
        Brand("sbi_mf", "SBI Mutual Fund", "SBI", 0xFF1A5EAB, kind = BrandKind.FUND_HOUSE, aliases = listOf("sbi mutual fund", "sbi mf")),
        Brand("hdfc_mf", "HDFC Mutual Fund", "HDFC", 0xFF004C8F, kind = BrandKind.FUND_HOUSE, aliases = listOf("hdfc mutual fund", "hdfc mf", "hdfc amc")),
        Brand("icici_mf", "ICICI Prudential MF", "IPRU", 0xFFB31B1B, kind = BrandKind.FUND_HOUSE, aliases = listOf("icici prudential mutual fund", "icici mf")),
        Brand("nippon_mf", "Nippon India MF", "NIP", 0xFFE60012, kind = BrandKind.FUND_HOUSE, aliases = listOf("nippon", "nippon india", "reliance mutual fund")),
        Brand("kotak_mf", "Kotak Mutual Fund", "KOTAK", 0xFFED1C24, kind = BrandKind.FUND_HOUSE, aliases = listOf("kotak mutual fund", "kotak mf")),
        Brand("aditya_mf", "Aditya Birla Sun Life MF", "ABSL", 0xFFC31F33, kind = BrandKind.FUND_HOUSE, aliases = listOf("aditya birla", "absl", "birla sun life")),
        Brand("uti_mf", "UTI Mutual Fund", "UTI", 0xFF0E4C92, kind = BrandKind.FUND_HOUSE, aliases = listOf("uti", "uti mutual fund")),
        Brand("mirae_mf", "Mirae Asset MF", "MIRAE", 0xFFF58220, kind = BrandKind.FUND_HOUSE, aliases = listOf("mirae", "mirae asset")),
        Brand("ppfas_mf", "Parag Parikh MF", "PPFAS", 0xFF1B365D, kind = BrandKind.FUND_HOUSE, aliases = listOf("parag parikh", "ppfas")),
        Brand("dsp_mf", "DSP Mutual Fund", "DSP", 0xFF000000, kind = BrandKind.FUND_HOUSE, aliases = listOf("dsp", "dsp mutual fund")),
        Brand("franklin_mf", "Franklin Templeton", "FT", 0xFF003865, kind = BrandKind.FUND_HOUSE, aliases = listOf("franklin", "franklin templeton")),
        Brand("motilal_mf", "Motilal Oswal MF", "MO", 0xFFF6A21E, 0xFF1A1A1A, BrandKind.FUND_HOUSE, listOf("motilal", "motilal oswal")),
        Brand("quant_mf", "Quant Mutual Fund", "QNT", 0xFF2D2A6E, kind = BrandKind.FUND_HOUSE, aliases = listOf("quant")),
        Brand("tata_mf", "Tata Mutual Fund", "TATA", 0xFF1F4E9D, kind = BrandKind.FUND_HOUSE, aliases = listOf("tata mutual fund", "tata mf")),

        Brand("zerodha", "Zerodha", "ZRD", 0xFF387ED1, kind = BrandKind.BROKER, aliases = listOf("zerodha", "kite"), senders = listOf("ZERODH"), domains = listOf("zerodha.com", "kite.zerodha.com")),
        Brand("groww", "Groww", "GRW", 0xFF00D09C, kind = BrandKind.BROKER, aliases = listOf("groww"), senders = listOf("GROWWS"), domains = listOf("groww.in")),
        Brand("upstox", "Upstox", "UPX", 0xFF5A298B, kind = BrandKind.BROKER, aliases = listOf("upstox"), domains = listOf("upstox.com")),
        Brand("angel", "Angel One", "ANGL", 0xFF1A3C8E, kind = BrandKind.BROKER, aliases = listOf("angel", "angel one", "angel broking")),
        Brand("cdsl", "CDSL", "CDSL", 0xFF00529B, kind = BrandKind.BROKER, aliases = listOf("cdsl"), senders = listOf("CDSLEV", "CDSLTX")),
        Brand("nsdl", "NSDL", "NSDL", 0xFF1B4F9C, kind = BrandKind.BROKER, aliases = listOf("nsdl"), senders = listOf("NSDLCS")),

        Brand("google", "Google", "G", 0xFF4285F4, kind = BrandKind.SERVICE, aliases = listOf("google", "gmail", "google account"), domains = listOf("google.com", "accounts.google.com", "gmail.com"), packageName = "com.google.android.gm"),
        Brand("facebook", "Facebook", "f", 0xFF1877F2, kind = BrandKind.SERVICE, aliases = listOf("facebook", "fb", "meta"), domains = listOf("facebook.com"), packageName = "com.facebook.katana"),
        Brand("instagram", "Instagram", "Ig", 0xFFC13584, kind = BrandKind.SERVICE, aliases = listOf("instagram", "insta"), domains = listOf("instagram.com"), packageName = "com.instagram.android"),
        Brand("linkedin", "LinkedIn", "in", 0xFF0A66C2, kind = BrandKind.SERVICE, aliases = listOf("linkedin"), domains = listOf("linkedin.com"), packageName = "com.linkedin.android"),
        Brand("x", "X", "X", 0xFF000000, kind = BrandKind.SERVICE, aliases = listOf("x", "twitter", "x / twitter"), domains = listOf("x.com", "twitter.com"), packageName = "com.twitter.android"),
        Brand("outlook", "Outlook", "O", 0xFF0078D4, kind = BrandKind.SERVICE, aliases = listOf("outlook", "hotmail", "microsoft", "outlook / hotmail"), domains = listOf("outlook.com", "live.com", "microsoft.com"), packageName = "com.microsoft.office.outlook"),
        Brand("yahoo", "Yahoo", "Y!", 0xFF6001D2, kind = BrandKind.SERVICE, aliases = listOf("yahoo"), domains = listOf("yahoo.com")),
        Brand("apple", "Apple", "A", 0xFF111111, kind = BrandKind.SERVICE, aliases = listOf("apple", "icloud", "apple id"), domains = listOf("apple.com", "icloud.com")),
        Brand("whatsapp", "WhatsApp", "WA", 0xFF25D366, kind = BrandKind.SERVICE, aliases = listOf("whatsapp"), packageName = "com.whatsapp"),
        Brand("amazon", "Amazon", "a", 0xFF232F3E, kind = BrandKind.SERVICE, aliases = listOf("amazon", "amazon.in", "amazon prime", "prime video"), domains = listOf("amazon.in", "amazon.com"), packageName = "in.amazon.mShop.android.shopping"),
        Brand("flipkart", "Flipkart", "FK", 0xFF2874F0, kind = BrandKind.SERVICE, aliases = listOf("flipkart"), domains = listOf("flipkart.com"), packageName = "com.flipkart.android"),
        Brand("netflix", "Netflix", "N", 0xFFE50914, kind = BrandKind.SERVICE, aliases = listOf("netflix"), domains = listOf("netflix.com"), packageName = "com.netflix.mediaclient"),
        Brand("spotify", "Spotify", "S", 0xFF1DB954, kind = BrandKind.SERVICE, aliases = listOf("spotify"), domains = listOf("spotify.com"), packageName = "com.spotify.music"),
        Brand("hotstar", "JioHotstar", "JH", 0xFF0F1C4D, kind = BrandKind.SERVICE, aliases = listOf("hotstar", "disney+ hotstar", "jiohotstar", "jio cinema"), domains = listOf("hotstar.com")),
        Brand("youtube", "YouTube Premium", "YT", 0xFFFF0000, kind = BrandKind.SERVICE, aliases = listOf("youtube", "youtube premium", "youtube music"), domains = listOf("youtube.com")),
        Brand("sonyliv", "Sony LIV", "LIV", 0xFF111111, kind = BrandKind.SERVICE, aliases = listOf("sonyliv", "sony liv")),
        Brand("zee5", "ZEE5", "Z5", 0xFF8230C6, kind = BrandKind.SERVICE, aliases = listOf("zee5")),
        Brand("google_one", "Google One", "G1", 0xFF34A853, kind = BrandKind.SERVICE, aliases = listOf("google one", "google storage")),
        Brand("icloud_plus", "iCloud+", "iC", 0xFF3693F3, kind = BrandKind.SERVICE, aliases = listOf("icloud+", "icloud plus")),
        Brand("microsoft365", "Microsoft 365", "M365", 0xFFD83B01, kind = BrandKind.SERVICE, aliases = listOf("microsoft 365", "office 365")),
        Brand("adobe", "Adobe", "Ad", 0xFFFA0F00, kind = BrandKind.SERVICE, aliases = listOf("adobe", "creative cloud")),
        Brand("jio", "Jio", "Jio", 0xFF0F3CC9, kind = BrandKind.SERVICE, aliases = listOf("jio", "reliance jio", "jiofiber"), senders = listOf("JIOINF", "JIOPAY")),
        Brand("airtel", "Airtel", "AIR", 0xFFE40000, kind = BrandKind.SERVICE, aliases = listOf("airtel", "airtel xstream"), senders = listOf("AIRTEL", "AIRINF")),
        Brand("vi", "Vi", "Vi", 0xFFEE2A24, kind = BrandKind.SERVICE, aliases = listOf("vi", "vodafone idea", "vodafone")),
        Brand("swiggy", "Swiggy", "SW", 0xFFFC8019, kind = BrandKind.SERVICE, aliases = listOf("swiggy", "swiggy one", "instamart")),
        Brand("zomato", "Zomato", "ZO", 0xFFE23744, kind = BrandKind.SERVICE, aliases = listOf("zomato", "zomato gold")),
        Brand("cultfit", "cult.fit", "cult", 0xFF111111, kind = BrandKind.SERVICE, aliases = listOf("cult", "cultfit", "cult.fit")),
        Brand("chatgpt", "ChatGPT", "GPT", 0xFF10A37F, kind = BrandKind.SERVICE, aliases = listOf("chatgpt", "openai")),
        Brand("claude", "Claude", "Cl", 0xFFD97757, kind = BrandKind.SERVICE, aliases = listOf("claude", "anthropic")),

        Brand("gpay", "Google Pay", "G", 0xFF4285F4, kind = BrandKind.PAY_APP, aliases = listOf("google pay", "gpay", "tez"), upiHandles = listOf("okaxis", "okhdfcbank", "okicici", "oksbi"), packageName = "com.google.android.apps.nbu.paisa.user"),
        Brand("phonepe", "PhonePe", "Pe", 0xFF5F259F, kind = BrandKind.PAY_APP, aliases = listOf("phonepe", "phone pe"), upiHandles = listOf("ybl", "ibl", "axl"), packageName = "com.phonepe.app"),
        Brand("paytm", "Paytm", "Pt", 0xFF00B9F1, kind = BrandKind.PAY_APP, aliases = listOf("paytm"), upiHandles = listOf("paytm", "ptyes", "ptaxis", "pthdfc", "ptsbi"), packageName = "net.one97.paytm"),
        Brand("bhim", "BHIM", "BHIM", 0xFF00599C, kind = BrandKind.PAY_APP, aliases = listOf("bhim"), upiHandles = listOf("upi"), packageName = "in.org.npci.upiapp"),
        Brand("cred", "CRED", "CRED", 0xFF111111, kind = BrandKind.PAY_APP, aliases = listOf("cred"), upiHandles = listOf("axisb"), packageName = "com.dreamplug.androidapp"),
        Brand("amazonpay", "Amazon Pay", "aP", 0xFF232F3E, kind = BrandKind.PAY_APP, aliases = listOf("amazon pay"), upiHandles = listOf("apl", "yapl", "rapl"), packageName = "in.amazon.mShop.android.shopping"),
    )

    private val byKey = all.associateBy { it.key }
    private val aliasIndex: Map<String, Brand> = buildMap {
        all.forEach { b ->
            // First registration wins, so a bank keeps "SBI" over "SBI Mutual Fund".
            putIfAbsent(norm(b.name), b)
            b.aliases.forEach { putIfAbsent(norm(it), b) }
            putIfAbsent(norm(b.short), b)
        }
    }
    private val senderIndex: Map<String, Brand> = buildMap { all.forEach { b -> b.senders.forEach { put(it.uppercase(), b) } } }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9+&]"), " ").replace(Regex("\\s+"), " ").trim()

    fun byKey(key: String?): Brand? = key?.let { byKey[it] }

    /** Typed names match through the alias list ("SBI", "State Bank", "State Bank of India"). */
    fun match(text: String?): Brand? {
        if (text.isNullOrBlank()) return null
        val n = norm(text)
        aliasIndex[n]?.let { return it }
        // Longest alias that starts the text wins: "SBI Savings" -> SBI, "HDFC NetBanking" -> HDFC.
        return aliasIndex.entries
            .filter { (alias, _) -> alias.length >= 2 && (n.startsWith("$alias ") || n == alias) }
            .maxByOrNull { it.key.length }?.value
    }

    fun search(query: String, kinds: Set<BrandKind> = BrandKind.entries.toSet()): List<Brand> {
        val q = norm(query)
        return all.filter { it.kind in kinds && (q.isEmpty() || norm(it.name).contains(q) || it.aliases.any { a -> norm(a).contains(q) }) }
    }

    /** Sender IDs like "AD-SBIINB" or "VM-HDFCBK-S": the part after the 2-letter prefix is matched. */
    fun bySender(header: String): Brand? {
        val parts = header.uppercase().split('-')
        val core = when {
            parts.size >= 2 && parts[0].length == 2 -> parts[1]
            else -> parts[0]
        }
        return senderIndex[core] ?: senderIndex.entries.firstOrNull { core.startsWith(it.key) }?.value
    }

    /** A bank's own UPI handle (@sbi, @hdfcbank…), not a payment app's partner handle. */
    fun bankForUpiHandle(upi: String): Brand? {
        val handle = upi.substringAfter('@', "").lowercase()
        if (handle.isEmpty()) return null
        return all.firstOrNull { it.kind == BrandKind.BANK && handle in it.upiHandles }
    }

    fun appForUpiHandle(upi: String): Brand? {
        val handle = upi.substringAfter('@', "").lowercase()
        return all.firstOrNull { it.kind == BrandKind.PAY_APP && handle in it.upiHandles }
    }

    fun byDomain(domain: String): Brand? {
        val d = domain.lowercase().removePrefix("www.")
        return all.firstOrNull { b -> b.domains.any { d == it || d.endsWith(".$it") } }
    }

    /** Unknown institutions get a clean round monogram, colour from the name. */
    fun monogram(name: String): Monogram {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val text = when {
            words.isEmpty() -> "?"
            words.size == 1 -> words[0].take(2).replaceFirstChar { it.uppercase() }
            else -> (words[0].take(1) + words[1].take(1)).uppercase()
        }
        val palette = listOf(0xFF6F5CE8, 0xFFB9481E, 0xFF4A3BB5, 0xFF8E5BD6, 0xFFD0603A, 0xFF5B4BC4, 0xFFA8502E)
        return Monogram(text, palette[abs(name.lowercase().hashCode()) % palette.size])
    }
}
