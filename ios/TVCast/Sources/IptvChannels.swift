import SwiftUI

/// Chaînes connues, reconnues dans l'adresse ou le titre du flux : leur vrai nom et leur couleur de marque
/// (port de `data/Channels.kt` d'Android, même table, générée depuis le fichier Kotlin). Une chaîne inconnue reçoit
/// une couleur tirée de son nom.
enum Channels {
    struct Known: Hashable {
        let name: String
        let hex: UInt32
        var color: Color { Color(hex: hex) }
    }

    private typealias Row = (String, String, UInt32)

    // Mot-clé (lettres et chiffres, sans accent) → chaîne. Les plus précis d'abord (« tv5mondeinfo » avant « tv5monde »).
    // Un mot-clé de moins de 4 caractères doit être un mot entier de l'adresse ou du titre.
    private static let list: [Row] = [
        // France — TNT et info
        ("tf1seriesfilms", "TF1 Séries Films", 0x6A2C91), ("tf1", "TF1", 0x1C3F94),
        ("france2", "France 2", 0xE4002B), ("france3", "France 3", 0x1F5AA8),
        ("france4", "France 4", 0x6E2C8F), ("france5", "France 5", 0x00A24E),
        ("franceo", "France Ô", 0x00A0DF), ("francetv", "france.tv", 0x1F1F1F),
        ("franceinfo", "franceinfo:", 0xF5A300), ("france24", "France 24", 0x0E70B6),
        ("canalplus", "Canal+", 0x1D1D1B), ("canal", "Canal+", 0x1D1D1B),
        ("arte", "Arte", 0xFA481C), ("m6", "M6", 0x4A4A4A), ("6ter", "6ter", 0x8E1F6B),
        ("w9", "W9", 0x7B2D8E), ("tmc", "TMC", 0x0072BC), ("tfx", "TFX", 0xE5007E),
        ("nrj12", "NRJ 12", 0xD50032), ("c8", "C8", 0x5B2A86), ("cstar", "CStar", 0xEF7D00),
        ("cnews", "CNews", 0xD6001C), ("bfmtv", "BFMTV", 0x0A3D8F), ("bfmbusiness", "BFM Business", 0x0A3D8F),
        ("bfmparis", "BFM Paris", 0x0A3D8F), ("bfm", "BFMTV", 0x0A3D8F), ("rmcstory", "RMC Story", 0x00A3E0),
        ("rmcdecouverte", "RMC Découverte", 0x00873E), ("rmcsport", "RMC Sport", 0x1D1D1B), ("rmc", "RMC", 0x1D1D1B),
        ("lci", "LCI", 0x233C8C), ("lequipe", "L'Équipe", 0xE30613), ("gulli", "Gulli", 0xF39200),
        ("cherie25", "Chérie 25", 0xE6007E), ("t18", "T18", 0x2B2B2B), ("novo19", "Novo 19", 0x2B2B2B),
        ("publicsenat", "Public Sénat", 0xB3122E), ("lcp", "LCP", 0x003A70), ("lcpan", "LCP", 0x003A70),
        ("parisprem", "Paris Première", 0x1D1D1B), ("teva", "Téva", 0xE5007E), ("rtl9", "RTL9", 0xD6001C),
        ("mcm", "MCM", 0x1D1D1B), ("planeteplus", "Planète+", 0x00A3E0), ("ushuaia", "Ushuaïa TV", 0x00873E),
        ("histoiretv", "Histoire TV", 0x7A1E1E), ("toutelhistoire", "Toute l'Histoire", 0x7A1E1E),
        ("museumtv", "Museum TV", 0x1D1D1B), ("kto", "KTO", 0x00539F), ("franceinter", "France Inter", 0xE2001A),
        ("bsmart", "B Smart", 0x1D1D1B), ("tv7", "TV7 Bordeaux", 0xE30613),
        // Jeunesse
        ("tiji", "TiJi", 0xF39200), ("canalj", "Canal J", 0x00A3E0), ("piwi", "Piwi+", 0x7AB800),
        ("teletoon", "Télétoon+", 0xE5007E), ("boomerang", "Boomerang", 0x00A3E0), ("cartoon", "Cartoon Network", 0x1D1D1B),
        ("disney", "Disney Channel", 0x1A4FA0), ("nickelodeon", "Nickelodeon", 0xFF6600), ("nickjr", "Nick Jr.", 0xFF6600),
        ("okoo", "Okoo", 0x7B2D8E), ("lumni", "Lumni", 0x00A3E0),
        // Musique
        ("mtv", "MTV", 0x1D1D1B), ("m6music", "M6 Music", 0x4A4A4A), ("nrjhits", "NRJ Hits", 0xD50032),
        ("tracetv", "Trace", 0x1D1D1B), ("traceurban", "Trace Urban", 0x1D1D1B), ("mezzo", "Mezzo", 0x7A1E1E), ("stingray", "Stingray", 0x1D1D1B),
        ("melodytv", "Melody", 0xB8860B), ("virginradio", "Virgin Radio TV", 0xE30613), ("rfm", "RFM TV", 0x00A3E0),
        // Sport
        ("eurosport", "Eurosport", 0x141B4D), ("beinsports", "beIN Sports", 0x5B2A86), ("bein", "beIN Sports", 0x5B2A86),
        ("infosport", "Infosport+", 0x1D1D1B), ("automoto", "Automoto", 0xE30613), ("golfplus", "Golf+", 0x00873E),
        ("equidia", "Equidia", 0x00873E), ("olympics", "Olympic Channel", 0x0081C8), ("redbull", "Red Bull TV", 0x1E2A5A),
        ("fifa", "FIFA+", 0x326295), ("dazn", "DAZN", 0x1D1D1B), ("ligue1", "Ligue 1+", 0x0B1F44),
        // Belgique
        ("rtbf", "RTBF", 0xE30613), ("laune", "La Une", 0xE30613), ("tipik", "Tipik", 0x00A3E0),
        ("latrois", "La Trois", 0x6E2C8F), ("rtltvi", "RTL TVI", 0xD6001C), ("clubrtl", "Club RTL", 0xD6001C),
        ("plugrtl", "Plug RTL", 0xD6001C), ("ln24", "LN24", 0x0A3D8F), ("bx1", "BX1", 0xE5007E),
        ("vrt", "VRT", 0x5A5A5A), ("een", "VRT 1", 0x5A5A5A), ("vtm", "VTM", 0xE30613),
        // Suisse
        ("rts", "RTS", 0xE30613), ("rtsun", "RTS 1", 0xE30613), ("rtsdeux", "RTS 2", 0xE30613),
        ("srf", "SRF", 0xAF0D1A), ("rsi", "RSI", 0x00539F), ("lemanbleu", "Léman Bleu", 0x00A3E0),
        ("tvm3", "TVM3", 0xE5007E), ("teleticino", "TeleTicino", 0x00539F),
        // Canada / Québec
        ("radiocanada", "ICI Radio-Canada", 0x1D1D1B), ("rdi", "ICI RDI", 0xE30613), ("icitele", "ICI Télé", 0x1D1D1B),
        ("xcanrdi", "ICI RDI", 0xE30613), ("xcancbft", "ICI Télé", 0x1D1D1B), ("amdici", "ICI Montréal", 0x1D1D1B),
        ("tva", "TVA", 0x00539F), ("lcn", "LCN", 0x00539F), ("noovo", "Noovo", 0xF5A300),
        ("telequebec", "Télé-Québec", 0x00A3E0), ("savoir", "Savoir Média", 0x7AB800), ("cbc", "CBC", 0xE30613),
        ("ctv", "CTV", 0x1D1D1B), ("cpac", "CPAC", 0x00539F), ("tfo", "TFO", 0x00A3E0),
        // Luxembourg, Monaco, Afrique francophone
        ("rtllu", "RTL Lëtzebuerg", 0xD6001C), ("tvmonaco", "TV Monaco", 0xE30613), ("mcrtv", "TV Monaco", 0xE30613),
        ("monacoinfo", "MonacoInfo", 0xE30613), ("rti", "RTI", 0xF39200), ("ortm", "ORTM", 0x00873E),
        ("rts1", "RTS Sénégal", 0x00873E), ("2m", "2M", 0xE30613), ("alaoula", "Al Aoula", 0x00873E),
        ("medi1", "Medi1 TV", 0x00539F), ("canal2", "Canal 2", 0x00539F), ("crtv", "CRTV", 0x00873E),
        ("tv5mondeinfo", "TV5Monde Info", 0x0091D2), ("tv5mondeafrique", "TV5Monde Afrique", 0x0091D2),
        ("tv5monde", "TV5Monde", 0x0091D2), ("tv5", "TV5Monde", 0x0091D2),
        // Info internationale
        ("euronews", "Euronews", 0x1E4FA3), ("cgtn", "CGTN", 0x0C4C8A), ("africanews", "Africanews", 0xC8102E),
        ("aljazeera", "Al Jazeera", 0xC8902E), ("dw", "DW", 0x05B2FC), ("bbcnews", "BBC News", 0xB80000),
        ("bbc", "BBC", 0x1D1D1B), ("cnn", "CNN", 0xCC0000), ("skynews", "Sky News", 0xC8102E),
        ("foxnews", "Fox News", 0x003366), ("msnbc", "MSNBC", 0x1D1D1B), ("nbc", "NBC", 0x1D1D1B),
        ("abcnews", "ABC News", 0x1D1D1B), ("cbsnews", "CBS News", 0x1D1D1B), ("bloomberg", "Bloomberg", 0x1D1D1B),
        ("trtworld", "TRT World", 0xE30613), ("nhk", "NHK World", 0xE30613), ("rtve", "RTVE", 0xE30613),
        ("rai", "Rai", 0x00539F), ("zdf", "ZDF", 0xFA7D19), ("ard", "Das Erste", 0x00539F), ("tagesschau", "tagesschau24", 0x00539F),
        ("i24", "i24news", 0x1D1D1B), ("france24arabic", "France 24", 0x0E70B6), ("rtl", "RTL", 0xD6001C),
        ("nasa", "NASA TV", 0x0B3D91), ("pluto", "Pluto TV", 0x1D1D1B), ("rakuten", "Rakuten TV", 0xBF0000),
        ("samsungtvplus", "Samsung TV Plus", 0x1428A0),
    ]

    // International. Les plus précis d'abord ; jamais un mot courant seul (« one », « news », « sport »…).
    private static let world: [Row] = [
        // Royaume-Uni, Irlande
        ("bbcone", "BBC One", 0xB80000), ("bbctwo", "BBC Two", 0x6B1A7A), ("bbcthree", "BBC Three", 0xE5007E),
        ("bbcfour", "BBC Four", 0x1D1D1B), ("bbcnews", "BBC News", 0xB80000), ("bbcworld", "BBC World News", 0xB80000),
        ("cbbc", "CBBC", 0x7AB800), ("cbeebies", "CBeebies", 0xF5A300), ("bbciplayer", "BBC iPlayer", 0xE5007E),
        ("itv1", "ITV1", 0x00A3E0), ("itv2", "ITV2", 0x00A3E0), ("itvx", "ITVX", 0x00A3E0), ("itv", "ITV", 0x00A3E0),
        ("channel4", "Channel 4", 0x1D1D1B), ("channel5", "Channel 5", 0xE30613), ("e4", "E4", 0x6B1A7A),
        ("film4", "Film4", 0x1D1D1B), ("gbnews", "GB News", 0x0A2D6E), ("talktv", "TalkTV", 0xE30613),
        ("rte", "RTÉ", 0x00873E), ("tg4", "TG4", 0x1D1D1B), ("s4c", "S4C", 0x00A3E0),
        // États-Unis
        ("abcnews", "ABC News", 0x1D1D1B), ("abcaustralia", "ABC Australia", 0x1D1D1B), ("abc", "ABC", 0x1D1D1B), ("cbs", "CBS", 0x1D1D1B), ("foxnews", "Fox News", 0x003366),
        ("foxbusiness", "Fox Business", 0x003366), ("foxsports", "Fox Sports", 0x003366), ("fox", "FOX", 0x1D1D1B),
        ("pbs", "PBS", 0x2638C4), ("cnbc", "CNBC", 0x005594), ("newsmax", "Newsmax", 0x003366),
        ("espn", "ESPN", 0xE30613), ("hbo", "HBO", 0x1D1D1B), ("amc", "AMC", 0x1D1D1B), ("tnt", "TNT", 0x1D1D1B),
        ("comedycentral", "Comedy Central", 0xF5A300), ("nationalgeographic", "National Geographic", 0xFFCE00),
        ("natgeo", "National Geographic", 0xFFCE00), ("discoverychannel", "Discovery", 0x00539F), ("discoveryplus", "discovery+", 0x00539F), ("historychannel", "History", 0x1D1D1B),
        ("animalplanet", "Animal Planet", 0x00873E), ("weatherchannel", "The Weather Channel", 0x00539F),
        ("cspan", "C-SPAN", 0x00539F), ("nasatv", "NASA TV", 0x0B3D91), ("pbskids", "PBS Kids", 0x7AB800),
        ("telemundo", "Telemundo", 0xE30613), ("univision", "Univision", 0x00A3E0), ("newsy", "Newsy", 0x1D1D1B),
        ("scrippsnews", "Scripps News", 0x00539F), ("livenow", "LiveNOW from FOX", 0x003366), ("cheddar", "Cheddar", 0xF5A300),
        ("tubi", "Tubi", 0xFF6600), ("roku", "The Roku Channel", 0x6C3C97), ("xumo", "Xumo", 0x7B2D8E),
        // Allemagne, Autriche
        ("daserste", "Das Erste", 0x00539F), ("zdfneo", "ZDFneo", 0xFA7D19), ("zdfinfo", "ZDFinfo", 0xFA7D19),
        ("3sat", "3sat", 0x1D1D1B), ("phoenixde", "phoenix", 0x1D1D1B), ("kika", "KiKA", 0x7AB800),
        ("rtlzwei", "RTLzwei", 0xD6001C), ("ntv", "n-tv", 0xE30613), ("prosieben", "ProSieben", 0xE30613),
        ("sat1", "SAT.1", 0x00539F), ("kabeleins", "Kabel Eins", 0x00539F), ("vox", "VOX", 0xE30613),
        ("weltde", "WELT", 0x00539F), ("welttv", "WELT", 0x00539F), ("br24", "BR", 0x00539F), ("wdr", "WDR", 0x00539F), ("ndr", "NDR", 0x00539F),
        ("mdr", "MDR", 0x00539F), ("swr", "SWR", 0x00539F), ("hrfernsehen", "hr", 0x00539F), ("rbb", "rbb", 0xE30613),
        ("orf1", "ORF 1", 0xE30613), ("orf2", "ORF 2", 0xE30613), ("orf", "ORF", 0xE30613), ("servustv", "ServusTV", 0x1D1D1B),
        // Espagne
        ("la1", "La 1", 0xE30613), ("la2", "La 2", 0xE30613), ("24h", "Canal 24 Horas", 0xE30613),
        ("antena3", "Antena 3", 0xF39200), ("lasexta", "laSexta", 0x7AB800), ("cuatro", "Cuatro", 0x1D1D1B),
        ("telecinco", "Telecinco", 0x00539F), ("tv3cat", "TV3", 0x1D1D1B), ("3cat", "3Cat", 0x1D1D1B),
        ("etb", "EITB", 0x00873E), ("eitb", "EITB", 0x00873E), ("canalsur", "Canal Sur", 0x00873E),
        ("telemadrid", "Telemadrid", 0xE30613), ("apunt", "À Punt", 0xF39200), ("tvg", "TVG", 0x00A3E0),
        ("clantv", "Clan", 0x7AB800), ("teledeporte", "Teledeporte", 0x00539F),
        // Italie
        ("rai1", "Rai 1", 0x00539F), ("rai2", "Rai 2", 0x00539F), ("rai3", "Rai 3", 0x00539F),
        ("rainews", "Rai News 24", 0x00539F), ("raisport", "Rai Sport", 0x00539F), ("raiplay", "RaiPlay", 0x00539F),
        ("canale5", "Canale 5", 0x00539F), ("italia1", "Italia 1", 0xE30613), ("rete4", "Rete 4", 0x00539F),
        ("la7", "La7", 0x00539F), ("tv8", "TV8", 0x1D1D1B), ("skytg24", "Sky TG24", 0x00539F),
        ("tgcom24", "TGCom24", 0xE30613), ("mediaset", "Mediaset", 0x00539F),
        // Portugal, Brésil
        ("rtp1", "RTP1", 0x00873E), ("rtp3", "RTP3", 0x00873E), ("rtp", "RTP", 0x00873E), ("sic", "SIC", 0xE30613),
        ("sicnoticias", "SIC Notícias", 0xE30613), ("tvi", "TVI", 0xE30613), ("cnnportugal", "CNN Portugal", 0xCC0000),
        ("globo", "Globo", 0x00539F), ("globonews", "GloboNews", 0x00539F), ("sbt", "SBT", 0x00539F),
        ("recordtv", "Record", 0x00539F), ("recordnews", "Record News", 0x00539F), ("bandtv", "Band", 0x00539F), ("bandnews", "BandNews", 0x00539F), ("tvcultura", "TV Cultura", 0x1D1D1B),
        ("cnnbrasil", "CNN Brasil", 0xCC0000), ("redetv", "RedeTV!", 0x00539F),
        // Pays-Bas, Nordiques
        ("npo1", "NPO 1", 0xFF6600), ("npo2", "NPO 2", 0xFF6600), ("npo3", "NPO 3", 0xFF6600), ("npo", "NPO", 0xFF6600),
        ("rtl4", "RTL 4", 0xD6001C), ("nosjournaal", "NOS", 0xE30613), ("nosnl", "NOS", 0xE30613), ("svt", "SVT", 0x1D1D1B), ("nrk", "NRK", 0x1D1D1B),
        ("yle", "Yle", 0x00A3E0), ("dr1", "DR1", 0xE30613), ("tv2", "TV 2", 0xE30613),
        // Europe centrale et de l'Est, Grèce, Turquie
        ("tvp", "TVP", 0x00539F), ("tvn24", "TVN24", 0xE30613), ("polsat", "Polsat", 0xF39200),
        ("ct24", "ČT24", 0x00539F), ("rtvslo", "RTV SLO", 0x00539F), ("hrt", "HRT", 0x00539F), ("rts1srb", "RTS", 0x00539F),
        ("ert", "ERT", 0x00539F), ("skai", "SKAI", 0x00539F), ("trt", "TRT", 0xE30613), ("trthaber", "TRT Haber", 0xE30613),
        ("ntvtr", "NTV", 0xE30613), ("haberturk", "Habertürk", 0xE30613), ("showtv", "Show TV", 0x1D1D1B),
        ("ukraine24", "Ukraine 24", 0x00539F), ("suspilne", "Suspilne", 0x1D1D1B), ("mtva", "M1", 0x00539F),
        ("protv", "Pro TV", 0x00539F), ("digi24", "Digi24", 0x00539F), ("tvr", "TVR", 0x00539F),
        // Monde arabe, Iran, Israël
        ("aljazeeramubasher", "Al Jazeera Mubasher", 0xC8902E), ("alarabiya", "Al Arabiya", 0x00539F),
        ("alhadath", "Al Hadath", 0xE30613), ("skynewsarabia", "Sky News Arabia", 0xC8102E), ("mbc", "MBC", 0x00539F),
        ("rotana", "Rotana", 0xB8860B), ("dmc", "DMC", 0x1D1D1B), ("alghad", "Alghad TV", 0xE30613),
        ("aloula", "Al Aoula", 0x00873E), ("ennahar", "Ennahar TV", 0xE30613), ("echorouk", "Echorouk", 0x00539F),
        ("elwatania", "El Watania", 0xE30613), ("kan11", "Kan 11", 0x1D1D1B), ("iranintl", "Iran International", 0x00539F),
        ("presstv", "Press TV", 0xE30613),
        // Asie, Océanie
        ("nhkworld", "NHK World", 0xE30613), ("kbs", "KBS", 0x00539F), ("arirang", "Arirang", 0x00539F),
        ("ytn", "YTN", 0x00539F), ("mbn", "MBN", 0xE30613), ("tvbs", "TVBS", 0x00539F), ("ctitv", "CTi", 0xE30613),
        ("cctv", "CCTV", 0xE30613), ("phoenixtv", "Phoenix TV", 0xF39200), ("channelnewsasia", "CNA", 0xE30613),
        ("cna", "CNA", 0xE30613), ("wion", "WION", 0x00539F), ("ndtv", "NDTV", 0xE30613), ("aajtak", "Aaj Tak", 0xE30613),
        ("indiatoday", "India Today", 0xE30613), ("ddnews", "DD News", 0x00539F), ("republicworld", "Republic", 0x1D1D1B), ("republictv", "Republic", 0x1D1D1B),
        ("zeenews", "Zee News", 0x6B1A7A), ("geonews", "Geo News", 0xE30613), ("aryn", "ARY News", 0xE30613),
        ("sbs", "SBS", 0xF5A300), ("tvnz", "TVNZ", 0x1D1D1B),
        ("abscbn", "ABS-CBN", 0x00539F), ("gma", "GMA", 0xE30613), ("thaipbs", "Thai PBS", 0x00539F), ("vtv", "VTV", 0xE30613),
        // Amériques latines
        ("tvpublica", "TV Pública", 0x00A3E0), ("telefe", "Telefe", 0x00539F), ("c5n", "C5N", 0xE30613),
        ("todonoticias", "TN", 0x00539F), ("canal13", "Canal 13", 0x00539F), ("24horas", "24 Horas", 0xE30613),
        ("tvn", "TVN", 0xE30613), ("televisa", "Televisa", 0x1D1D1B), ("azteca", "TV Azteca", 0x00873E),
        ("milenio", "Milenio", 0x1D1D1B), ("caracol", "Caracol", 0x00539F), ("rcn", "RCN", 0xE30613),
        ("telesur", "teleSUR", 0xE30613), ("ntn24", "NTN24", 0xE30613), ("dwespanol", "DW Español", 0x05B2FC),
        ("cnnenespanol", "CNN en Español", 0xCC0000), ("cnnespanol", "CNN en Español", 0xCC0000), ("ecuavisa", "Ecuavisa", 0x00539F), ("latinatv", "Latina", 0x00539F),
        // Afrique
        ("sabc", "SABC", 0x00539F), ("enca", "eNCA", 0xE30613), ("newzroom", "Newzroom Afrika", 0xE30613),
        ("nta", "NTA", 0x00873E), ("channelstv", "Channels TV", 0x00539F), ("arisenews", "Arise News", 0x1D1D1B), ("arisetv", "Arise News", 0x1D1D1B),
        ("citizentv", "Citizen TV", 0xE30613), ("ntvkenya", "NTV Kenya", 0xE30613), ("kbc", "KBC", 0x00539F),
        ("ebc", "EBC", 0x00539F), ("ghanatv", "GTV", 0x00873E), ("joynews", "Joy News", 0xE30613),
        // International (anglais), documentaires, divertissement
        ("cnninternational", "CNN International", 0xCC0000), ("euronewsenglish", "Euronews", 0x1E4FA3),
        ("france24english", "France 24", 0x0E70B6), ("dwenglish", "DW", 0x05B2FC), ("aljazeeraenglish", "Al Jazeera English", 0xC8902E),
        ("trtworld", "TRT World", 0xE30613), ("cgtnamerica", "CGTN America", 0x0C4C8A), ("rtenews", "RTÉ News", 0x00873E),
        ("bloombergtv", "Bloomberg", 0x1D1D1B), ("reuters", "Reuters", 0xFF8000), ("apnews", "AP", 0x1D1D1B),
        ("eurosport1", "Eurosport 1", 0x141B4D), ("eurosport2", "Eurosport 2", 0x141B4D), ("skysports", "Sky Sports", 0xE30613),
        ("btsport", "TNT Sports", 0x1D1D1B), ("tntsports", "TNT Sports", 0x1D1D1B), ("nbcsports", "NBC Sports", 0x1D1D1B),
        ("wwe", "WWE", 0x1D1D1B), ("nfl", "NFL", 0x013369), ("nba", "NBA", 0x1D428A), ("mlb", "MLB", 0x041E42),
        ("nhl", "NHL", 0x1D1D1B), ("f1tv", "F1 TV", 0xE10600), ("motorvision", "Motorvision", 0xE30613),
        ("fashiontv", "Fashion TV", 0x1D1D1B), ("ftv", "Fashion TV", 0x1D1D1B), ("travelxp", "Travelxp", 0x00A3E0),
        ("insighttv", "Insight TV", 0x1D1D1B), ("docubox", "Docubox", 0x1D1D1B), ("curiositystream", "Curiosity", 0x00539F),
        ("smithsonian", "Smithsonian", 0xF5A300), ("bloombergquint", "Bloomberg", 0x1D1D1B), ("skyarts", "Sky Arts", 0x6B1A7A),
        ("skynewsau", "Sky News Australia", 0xC8102E), ("skynews", "Sky News", 0xC8102E),
    ]

    /// Table dans l'ordre de recherche d'Android (WORLD puis LIST).
    private static let table: [(String, Known)] = (world + list).map { ($0.0, Known(name: $0.1, hex: $0.2)) }

    private static let palette: [UInt32] = [0x2E6F8E, 0x7A3E9D, 0x2F8F6B, 0xB5523B, 0x3A5BA0, 0x8E6A2E, 0x9C2F5A]

    /// Couleur d'une chaîne inconnue : tirée de son nom, toujours la même (même calcul que String.hashCode() de Java).
    static func colorFor(_ name: String) -> Color { Color(hex: hexFor(name)) }

    static func hexFor(_ name: String) -> UInt32 {
        palette[Int(Iptv.javaHash(name) & 0x7fffffff) % palette.count]
    }

    /// La couleur de la chaîne : celle de sa marque si elle est connue, sinon celle tirée de son nom.
    static func brand(_ name: String) -> Color { Color(hex: find(name)?.hex ?? hexFor(name)) }

    /// Chaîne reconnue dans [text] (adresse et titre du flux), ou nil. « France 2 » comme « france-2 » ou « france2 ».
    static func find(_ text: String) -> Known? {
        // Mémorisé : chaque tuile de chaîne le demande à chaque affichage.
        lock.lock()
        if let hit = memo[text] { lock.unlock(); return hit }
        lock.unlock()
        let found = search(text)
        lock.lock()
        if memo.count > 4000 { memo.removeAll() }
        memo[text] = .some(found)
        lock.unlock()
        return found
    }

    private static let lock = NSLock()
    private static var memo: [String: Known?] = [:]

    private static func search(_ text: String) -> Known? {
        let words = Iptv.words(text.replacingOccurrences(of: "+", with: "plus"))
        // Mots seuls, et mots collés deux ou trois à la suite (« france » « 2 » → « france2 »).
        var tokens = words
        if words.count >= 2 { for i in 0..<(words.count - 1) { tokens.append(words[i] + words[i + 1]) } }
        if words.count >= 3 { for i in 0..<(words.count - 2) { tokens.append(words[i] + words[i + 1] + words[i + 2]) } }
        for (kw, known) in table where tokens.contains(where: { $0 == kw || (kw.count >= 4 && $0.hasPrefix(kw)) }) {
            return known
        }
        return nil
    }
}
