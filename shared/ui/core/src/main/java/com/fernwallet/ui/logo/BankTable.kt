package com.fernwallet.ui.logo

// The worldwide bank and financial-service catalogue, one row per entry:
//   id | name | aliases (;) | ISO 3166 country | kind | badge colour (RGB hex)
// kind: B bank, N neobank or digital bank, W wallet or payment service, C card issuer, X card network,
//       L buy now pay later, I investing, K crypto exchange.
// Within a country the rows run from the best known down; the bank selector offers the first ones first.
// No artwork is bundled for these (see ICON_LICENSES.md, "Bank logos"): each shows its type's pictogram on its colour.
internal const val BankTable = """
rblbank|RBL Bank|rbl;ratnakar bank|IN|B|21409A
indianbank|Indian Bank|indian bank india|IN|B|0B3C7D
onecard|OneCard|one card;fpl technologies|IN|C|1A1A1A
bandhan|Bandhan Bank|bandhan|IN|B|E2231A
southindianbank|South Indian Bank|sib|IN|B|DB1F26
karurvysya|Karur Vysya Bank|kvb;karur vysya|IN|B|1F4E9A
cityunion|City Union Bank|cub|IN|B|00549F
tmb|Tamilnad Mercantile Bank|tmb;tamilnad mercantile|IN|B|1B5E9B
dcbbank|DCB Bank|dcb;development credit bank|IN|B|6E2A82
equitas|Equitas Small Finance Bank|equitas;esfb|IN|B|C8102E
ujjivan|Ujjivan Small Finance Bank|ujjivan;usfb|IN|B|F26A21
janasf|Jana Small Finance Bank|jana|IN|B|00A651
bankofmaharashtra|Bank of Maharashtra|mahabank;bom|IN|B|E5262A
centralbank|Central Bank of India|cbi;central bank|IN|B|C1272D
iob|Indian Overseas Bank|iob|IN|B|0A4B8F
ucobank|UCO Bank|uco|IN|B|0067B1
psb|Punjab & Sind Bank|psb;punjab and sind|IN|B|F6A21C
jkbank|Jammu & Kashmir Bank|j&k bank;jkb|IN|B|0B5FA8
saraswat|Saraswat Bank|saraswat co-operative|IN|B|C9242C
sbicard|SBI Card|sbi cards;sbi credit card|IN|C|2A55A3
airtelpayments|Airtel Payments Bank|airtel bank;airtel money|IN|N|ED1C24
ippb|India Post Payments Bank|ippb;post office|IN|N|D6202A
paytmbank|Paytm Payments Bank|ppbl|IN|N|00B9F5
niyo|Niyo|niyo global;niyo x|IN|N|1B2B6B
navi|Navi|navi app;navi finserv|IN|N|1D1D6C
bharatpe|BharatPe|bharat pe|IN|W|00B6E3
tataneu|Tata Neu|neu;tata pay;neupass|IN|W|3A1E78
supermoney|super.money|supermoney;flipkart super money|IN|W|6A3BE8
kreditbee|KreditBee|kredit bee|IN|L|FF6B35
lazypay|LazyPay|lazy pay|IN|L|1F2ED0
simpl|Simpl|simpl pay|IN|L|10B6A0
postpe|PostPe|post pe|IN|L|7B4DE3
unicards|Uni Cards|uni pay later;uni|IN|C|1D1D1D
scapia|Scapia|scapia card|IN|C|1E2A78
olamoney|Ola Money|ola|IN|W|1C1C1C
indmoney|INDmoney|ind money|IN|I|1AC9A1
angelone|Angel One|angel broking;angel|IN|I|E5662D
dhan|Dhan|dhan app;raise|IN|I|2A6EF5
paytmmoney|Paytm Money|paytm money|IN|I|00BAF2
icicidirect|ICICI Direct|icici securities|IN|I|C8442C
kotaksecurities|Kotak Securities|kotak neo|IN|I|E10B1D
fivepaisa|5paisa|5 paisa|IN|I|2E8B57
smallcase|smallcase|small case|IN|I|1F6FEB
coindcx|CoinDCX|coin dcx|IN|K|0A2A66
wazirx|WazirX|wazir x|IN|K|2D6AE0
coinswitch|CoinSwitch|coin switch|IN|K|2D5BFF
hsbcindia|HSBC India|hsbc india;hong kong and shanghai banking|IN|B|DB0011
citiindia|Citibank India|citi india;citibank n.a. india|IN|B|003B70
scbindia|Standard Chartered India|standard chartered bank india;stanchart india|IN|B|0473EA
dbsindia|DBS Bank India|dbs india;digibank india|IN|B|E31B23
bobcard|BOBCARD|bob card;bank of baroda credit card;bob financial|IN|C|F26522
csbbank|CSB Bank|csb;catholic syrian bank|IN|B|0A5CA8
dhanlaxmi|Dhanlaxmi Bank|dhanlakshmi|IN|B|0B6E3A
esaf|ESAF Small Finance Bank|esaf|IN|B|0F6AB4
karnatakabank|Karnataka Bank|kbl|IN|B|00529B
nainital|Nainital Bank|nainital|IN|B|0B5FA8
sbmindia|SBM Bank India|sbm|IN|B|7A1F2B
suryoday|Suryoday Small Finance Bank|suryoday|IN|B|007EC3
unitysfb|Unity Small Finance Bank|unity bank|IN|B|E4002B
utkarsh|Utkarsh Small Finance Bank|utkarsh|IN|B|00A859
standardchartered|Standard Chartered|stanchart;scb;sc bank|GB|B|0473EA
dbsbank|DBS Bank|dbs;digibank|SG|B|E31B23
deutschebank|Deutsche Bank|db|DE|B|0018A8
hdfcsecurities|HDFC Securities|hdfc sec|IN|I|0D4D8B
bkash|bKash|b kash|BD|W|E2136E
nagad|Nagad|nagad bd|BD|W|F6921E
dutchbangla|Dutch-Bangla Bank|dbbl;rocket|BD|B|0E7C3A
brac|BRAC Bank|brac|BD|B|00A859
islamibank|Islami Bank Bangladesh|ibbl|BD|B|0C7C59
hbl|Habib Bank Limited|hbl|PK|B|00826B
ubl|United Bank Limited|ubl;omni|PK|B|1B6DB6
meezan|Meezan Bank|meezan|PK|B|6C2C83
allied|Allied Bank|abl|PK|B|006B3F
mcb|MCB Bank|muslim commercial bank|PK|B|007A3D
easypaisa|Easypaisa|easy paisa;telenor microfinance|PK|W|2DB34A
jazzcash|JazzCash|jazz cash;mobilink|PK|W|D4202A
sadapay|SadaPay|sada pay|PK|N|1AC5A0
nayapay|NayaPay|naya pay|PK|N|2E6BFF
commercialbanklk|Commercial Bank of Ceylon|combank;commercial bank|LK|B|0B5CA8
peoplesbank|People's Bank|peoples bank sri lanka|LK|B|E1261C
boclk|Bank of Ceylon|boc;boc sri lanka|LK|B|F5B800
hnblk|Hatton National Bank|hnb|LK|B|FDB913
sampath|Sampath Bank|sampath|LK|B|E8591A
esewa|eSewa|e sewa|NP|W|60BB46
khalti|Khalti|khalti digital wallet|NP|W|5D2E91
nabilbank|Nabil Bank|nabil|NP|B|D6202A
nicasia|NIC Asia Bank|nic asia|NP|B|D61F2C
wellsfargo|Wells Fargo|wf;wells|US|B|D71E28
usbank|U.S. Bank|us bank;usb|US|B|0C2074
pncbank|PNC Bank|pnc|US|B|F58025
truist|Truist|bb&t;suntrust|US|B|2E1A47
capitalone|Capital One|cap one;c1|US|C|D03027
discover|Discover|discover bank;discover card|US|C|FF6000
citizensbank|Citizens Bank|citizens|US|B|00A94F
tdbankus|TD Bank (US)|td bank;td america|US|B|34B233
fifththird|Fifth Third Bank|5/3;fifth third|US|B|00843D
keybank|KeyBank|key bank;key|US|B|CC0000
regions|Regions Bank|regions|US|B|3D8C40
huntington|Huntington Bank|huntington|US|B|008E5A
mtbank|M&T Bank|m&t;mtb|US|B|00553E
ally|Ally Bank|ally;ally financial|US|N|650298
sofi|SoFi|sofi bank;social finance|US|N|00A4E0
chime|Chime|chime bank|US|N|1EC677
marcus|Marcus by Goldman Sachs|marcus;goldman sachs|US|N|1F2A44
synchrony|Synchrony|synchrony bank|US|C|FFC72C
barclaysus|Barclays US|barclays us|US|C|00AEEF
usaa|USAA|usaa bank|US|B|00538B
navyfederal|Navy Federal Credit Union|nfcu;navy federal|US|B|003A70
varo|Varo Bank|varo|US|N|1D1D1B
currentbank|Current|current bank|US|N|2B2BDB
dave|Dave|dave bank|US|N|1AC96F
mercury|Mercury|mercury bank|US|N|4F3CC9
applecard|Apple Card|apple card;goldman|US|C|8E8E93
zelle|Zelle|zelle pay|US|W|6D1ED4
schwab|Charles Schwab|schwab|US|I|00A0DF
fidelity|Fidelity|fidelity investments|US|I|4B9A2A
vanguard|Vanguard|vanguard group|US|I|96151D
robinhood|Robinhood|robin hood|US|I|00C805
etrade|E*TRADE|etrade;e-trade|US|I|6633CC
merrilledge|Merrill|merrill lynch;merrill edge|US|I|012169
morganstanley|Morgan Stanley|ms|US|I|0A3A7A
interactivebrokers|Interactive Brokers|ibkr;ib|US|I|D81222
webull|Webull|we bull|US|I|1A7BFF
coinbase|Coinbase|coin base|US|K|0052FF
kraken|Kraken|kraken exchange|US|K|5741D9
gemini|Gemini|gemini exchange|US|K|00DCFA
affirm|Affirm|affirm pay|US|L|0FA0EA
sezzle|Sezzle|sezzle pay|US|L|3D2B7E
discovernetwork|Discover Network|discover global network;diners|US|X|FF6000
rbc|RBC Royal Bank|royal bank of canada;rbc|CA|B|005DAA
td|TD Canada Trust|td bank;td canada|CA|B|34B233
bmo|BMO|bank of montreal;bmo harris|CA|B|0079C1
scotiabank|Scotiabank|scotia;bank of nova scotia|CA|B|EC111A
cibc|CIBC|canadian imperial bank of commerce|CA|B|C41F3E
nationalbankca|National Bank of Canada|banque nationale;nbc|CA|B|E1251B
desjardins|Desjardins|caisse desjardins|CA|B|00874E
tangerine|Tangerine|tangerine bank|CA|N|F58220
simplii|Simplii Financial|simplii|CA|N|D2232A
eqbank|EQ Bank|equitable bank;eq|CA|N|7A2A83
koho|KOHO|koho financial|CA|N|1D1D1B
neofinancial|Neo Financial|neo|CA|N|F25C54
atbfinancial|ATB Financial|atb|CA|B|0066B3
wealthsimple|Wealthsimple|wealth simple|CA|I|1A1A1A
interac|Interac|interac e-transfer;etransfer|CA|W|FDB913
barclays|Barclays|barclays uk|GB|B|00AEEF
lloyds|Lloyds Bank|lloyds|GB|B|006A4D
natwest|NatWest|national westminster;rbs;royal bank of scotland|GB|B|42145F
santanderuk|Santander UK|santander uk|GB|B|EC0000
halifax|Halifax|halifax bank|GB|B|0060A9
nationwide|Nationwide Building Society|nationwide|GB|B|D9262C
tsb|TSB Bank|tsb|GB|B|00A0DF
monzo|Monzo|monzo bank|GB|N|14233C
starling|Starling Bank|starling|GB|N|6935D3
firstdirect|First Direct|first direct|GB|B|1D1D1D
metrobank|Metro Bank|metro|GB|B|E5242B
virginmoney|Virgin Money|virgin|GB|B|D8232A
mbna|MBNA|mbna cards|GB|C|0A4B8F
chasegb|Chase UK|chase uk|GB|N|117ACA
kroo|Kroo|kroo bank|GB|N|2B2B2B
atombank|Atom bank|atom|GB|N|1E1E1E
trading212|Trading 212|trading 212|GB|I|2A9DF4
freetrade|Freetrade|free trade|GB|I|2E45E8
hargreaves|Hargreaves Lansdown|hl|GB|I|D6202A
clearpay|Clearpay|clear pay|GB|L|B2FCE4
n26|N26|n26 bank|DE|N|36A18B
commerzbank|Commerzbank|commerz|DE|B|FFCC33
dkb|DKB|deutsche kreditbank|DE|B|0B7BB5
sparkasse|Sparkasse|sparkassen|DE|B|FF0000
volksbank|Volksbank Raiffeisenbank|vr bank;volksbank|DE|B|003DA5
ingdiba|ING Germany|ing diba;ing de|DE|B|FF6200
comdirect|comdirect|comdirect bank|DE|B|FFCC00
postbank|Postbank|post bank|DE|B|FFCC00
traderepublic|Trade Republic|trade republic|DE|I|1A1A1A
scalable|Scalable Capital|scalable|DE|I|1F2A44
giropay|giropay|giro pay|DE|W|003A7D
girocard|girocard|giro card|DE|X|005DA9
bnpparibas|BNP Paribas|bnp|FR|B|00915A
societegenerale|Societe Generale|socgen;sg|FR|B|E9041E
creditagricole|Credit Agricole|ca|FR|B|007A53
lcl|LCL|credit lyonnais|FR|B|1F4FA3
bpce|Banque Populaire|banque populaire;bpce|FR|B|0070B8
caissedepargne|Caisse d'Epargne|caisse epargne|FR|B|E4002B
labanquepostale|La Banque Postale|banque postale|FR|B|0F4C9B
boursorama|Boursorama Banque|boursorama;boursobank|FR|N|FF0066
hellobank|Hello bank!|hello bank|FR|N|00A0E0
cartesbancaires|Cartes Bancaires|cb;carte bleue|FR|X|0F6AB4
ing|ING|ing bank;ing group|NL|B|FF6200
abnamro|ABN AMRO|abn|NL|B|007D6E
rabobank|Rabobank|rabo|NL|B|0033A0
bunq|bunq|bunq bank|NL|N|3DB1E5
ideal|iDEAL|ideal payment|NL|W|CC0066
adyen|Adyen|adyen pay|NL|W|0ABF53
bancontact|Bancontact|bancontact payconiq|BE|W|005498
kbc|KBC Bank|kbc;cbc|BE|B|009CDE
belfius|Belfius|belfius bank|BE|B|E5006E
unicredit|UniCredit|unicredit bank|IT|B|E2001A
intesasanpaolo|Intesa Sanpaolo|intesa;isp|IT|B|00A859
bancoposta|Poste Italiane|postepay;bancoposta|IT|B|FFDD00
fineco|Fineco|fineco bank|IT|N|2B5DA9
mediolanum|Banca Mediolanum|mediolanum|IT|B|00A0DF
satispay|Satispay|satis pay|IT|W|F5392A
bbva|BBVA|bbva espana|ES|B|004481
caixabank|CaixaBank|la caixa|ES|B|007EAE
santander|Banco Santander|santander|ES|B|EC0000
sabadell|Banco Sabadell|sabadell|ES|B|0072CE
bankinter|Bankinter|bankinter|ES|B|FF6600
openbank|Openbank|open bank|ES|N|E4002B
bizum|Bizum|bizum pay|ES|W|05C3DD
millennium|Millennium bcp|bcp;millennium|PT|B|D6202A
cgd|Caixa Geral de Depositos|cgd;caixa geral|PT|B|E4002B
novobanco|Novo Banco|novo banco|PT|B|00A19A
mbway|MB WAY|mbway;mb way|PT|W|E4002B
ubs|UBS|ubs switzerland|CH|B|EC0000
creditsuisse|Credit Suisse|cs|CH|B|1B4F9C
postfinance|PostFinance|post finance|CH|B|FFCC00
raiffeisench|Raiffeisen Switzerland|raiffeisen schweiz|CH|B|FFED00
zkb|Zurcher Kantonalbank|zkb|CH|B|0067B1
twint|TWINT|twint pay|CH|W|1F1F1F
raiffeisen|Raiffeisen Bank|raiffeisen;rbi|AT|B|FFED00
erstebank|Erste Bank|erste;sparkasse oesterreich|AT|B|0A5BA9
bankaustria|Bank Austria|bank austria|AT|B|E3001B
nordea|Nordea|nordea bank|FI|B|0000A0
danskebank|Danske Bank|danske|DK|B|003755
jyskebank|Jyske Bank|jyske|DK|B|006F9F
mobilepay|MobilePay|mobile pay|DK|W|5A78FF
dankort|Dankort|dan kort|DK|X|D6202A
swedbank|Swedbank|swed|SE|B|FF5F00
seb|SEB|skandinaviska enskilda banken|SE|B|60CD18
handelsbanken|Handelsbanken|svenska handelsbanken|SE|B|005AAA
klarna|Klarna|klarna pay;pay later|SE|L|FFB3C7
swish|Swish|swish pay|SE|W|1E1E1E
dnb|DNB|den norske bank|NO|B|007272
vipps|Vipps|vipps mobilepay|NO|W|FF5B24
sbanken|Sbanken|s banken|NO|N|2F2F2F
pkobp|PKO Bank Polski|pko;pko bp|PL|B|003574
mbank|mBank|m bank|PL|B|E2001A
pekao|Bank Pekao|pekao|PL|B|D6202A
santanderpl|Santander Bank Polska|bzwbk;santander polska|PL|B|EC0000
blik|BLIK|blik payment|PL|W|0099DC
revolutbank|Revolut Bank|revolut business|LT|N|191C1F
ceskasporitelna|Ceska sporitelna|cs;ceska spořitelna|CZ|B|0078D2
csob|CSOB|ceskoslovenska obchodni banka|CZ|B|00539F
komercni|Komercni banka|kb;komerční banka|CZ|B|FFD100
otp|OTP Bank|otp|HU|B|4FA32E
kh|K&H Bank|k&h|HU|B|009A44
nationalbankgr|National Bank of Greece|nbg;ethniki|GR|B|003D7C
piraeus|Piraeus Bank|piraeus|GR|B|F6A800
eurobank|Eurobank|euro bank|GR|B|E4002B
alphabank|Alpha Bank|alpha|GR|B|0A59A5
isbank|Isbank|is bankasi;turkiye is bankasi|TR|B|0F4C9B
garanti|Garanti BBVA|garanti bankasi|TR|B|00A35C
akbank|Akbank|akbank|TR|B|E10A17
ziraat|Ziraat Bankasi|ziraat|TR|B|E5262A
yapikredi|Yapi Kredi|yapi ve kredi|TR|B|004A97
troy|Troy|troy card|TR|X|00A3E0
sber|Sberbank|sber;sberbank online|RU|B|21A038
tbank|T-Bank|tinkoff;t bank|RU|N|FFDD2D
alfabank|Alfa-Bank|alfa bank;alfa|RU|B|EF3124
vtb|VTB|vtb bank|RU|B|009FDF
mir|Mir|mir card;nspk|RU|X|4DB45E
monobank|monobank|mono bank|UA|N|1D1D1B
privatbank|PrivatBank|privat24;privat bank|UA|B|7BB92D
emiratesnbd|Emirates NBD|enbd;liv|AE|B|E3002B
adcb|ADCB|abu dhabi commercial bank|AE|B|D6202A
fab|First Abu Dhabi Bank|fab;nbad|AE|B|00548F
mashreq|Mashreq|mashreq neo|AE|B|FF6600
dib|Dubai Islamic Bank|dib|AE|B|0B8A4D
rakbank|RAKBANK|rak bank|AE|B|D6202A
wio|Wio Bank|wio|AE|N|1D1D1D
alrajhi|Al Rajhi Bank|rajhi|SA|B|0A4C95
snb|Saudi National Bank|snb;alahli;ncb|SA|B|007A3D
riyadbank|Riyad Bank|riyad|SA|B|005B8E
alinma|Alinma Bank|alinma|SA|B|00693E
stcpay|stc pay|stc bank;stcpay|SA|W|4F008C
mada|mada|mada card|SA|X|00A3AD
qnb|QNB|qatar national bank|QA|B|7A1C3D
kfh|Kuwait Finance House|kfh;kfh bank|KW|B|0B5A9B
nbk|National Bank of Kuwait|nbk|KW|B|00528A
bankhapoalim|Bank Hapoalim|hapoalim|IL|B|D6202A
bankleumi|Bank Leumi|leumi|IL|B|0070BA
bit|Bit|bit payment;bit app|IL|W|1B9CFC
nbe|National Bank of Egypt|nbe|EG|B|005B3E
cib|CIB Egypt|commercial international bank;cib|EG|B|003A70
banquemisr|Banque Misr|misr|EG|B|C8102E
fawry|Fawry|fawry pay|EG|W|FDB913
attijariwafa|Attijariwafa Bank|attijari|MA|B|E85D04
mpesa|M-Pesa|mpesa;safaricom m-pesa|KE|W|4CAF50
equitybank|Equity Bank|equity|KE|B|A5282E
kcb|KCB Bank|kenya commercial bank|KE|B|006837
coopbankke|Co-operative Bank of Kenya|co-op bank|KE|B|00843D
standardbank|Standard Bank|stanbic;standard bank group|ZA|B|0033A1
fnb|FNB|first national bank|ZA|B|00A9A7
absa|Absa|absa bank|ZA|B|AF144B
nedbank|Nedbank|ned bank|ZA|B|006F3C
capitec|Capitec Bank|capitec|ZA|B|0072BC
tymebank|TymeBank|tyme bank;tyme|ZA|N|F6A800
discoverybank|Discovery Bank|discovery|ZA|N|0B1F4B
gtbank|GTBank|guaranty trust bank;gtco|NG|B|E04E1B
zenith|Zenith Bank|zenith|NG|B|E31F26
accessbank|Access Bank|access|NG|B|F26B21
uba|UBA|united bank for africa|NG|B|D32027
firstbanknigeria|FirstBank Nigeria|first bank;firstbank|NG|B|003A70
opay|OPay|o pay|NG|W|1DCF9F
palmpay|PalmPay|palm pay|NG|W|7C3AED
kuda|Kuda|kuda bank|NG|N|40196D
moniepoint|Moniepoint|monie point|NG|N|0B5FFF
flutterwave|Flutterwave|flutter wave;barter|NG|W|F5A623
paystack|Paystack|pay stack|NG|W|00C3F7
mtnmomo|MTN MoMo|mtn mobile money;momo|GH|W|FFCC00
airtelmoney|Airtel Money|airtel money africa|KE|W|ED1C24
wave|Wave|wave mobile money|SN|W|1DC8F2
orangemoney|Orange Money|orange money|CI|W|FF7900
cmb|China Merchants Bank|cmb;zhaoshang|CN|B|C8161D
icbc|ICBC|industrial and commercial bank of china|CN|B|C7000B
ccb|China Construction Bank|ccb;jianshe|CN|B|0066B3
abchina|Agricultural Bank of China|abc;nongye|CN|B|009A44
boc|Bank of China|boc china|CN|B|A71D31
bocom|Bank of Communications|bocom;jiaotong|CN|B|1D3C8A
pingan|Ping An Bank|ping an|CN|B|F36F21
alipay|Alipay|ant fortune;zhifubao|CN|W|1677FF
wechatpay|WeChat Pay|weixin pay;wechat|CN|W|07C160
unionpay|UnionPay|union pay;yinlian|CN|X|0F6FB7
mufg|MUFG Bank|mitsubishi ufj;mufg|JP|B|E60012
smbc|SMBC|sumitomo mitsui;smbc bank|JP|B|1D8A4C
mizuho|Mizuho Bank|mizuho|JP|B|0E3E8D
rakutenbank|Rakuten Bank|rakuten;rakuten card|JP|N|BF0000
paypay|PayPay|pay pay|JP|W|FF0033
japanpostbank|Japan Post Bank|yucho;jp bank|JP|B|009944
sonybank|Sony Bank|sony|JP|N|1D1D1D
aeon|AEON Bank|aeon;aeon card|JP|C|C70067
jcb|JCB|japan credit bureau|JP|X|0B4EA2
linepay|LINE Pay|line pay|JP|W|06C755
kbkookmin|KB Kookmin Bank|kookmin;kb|KR|B|FFB81C
shinhan|Shinhan Bank|shinhan|KR|B|0046FF
woori|Woori Bank|woori|KR|B|0067AC
hana|Hana Bank|hana|KR|B|009490
kakaobank|KakaoBank|kakao bank|KR|N|FFE300
tossbank|Toss Bank|toss;toss bank|KR|N|0064FF
naverpay|Naver Pay|naver pay|KR|W|03C75A
bccard|BC Card|bc card|KR|X|E60012
ocbc|OCBC|oversea-chinese banking|SG|B|E60012
uob|UOB|united overseas bank|SG|B|0A1E5A
posb|POSB|posb bank|SG|B|F36F21
grabpay|GrabPay|grab;grab pay|SG|W|00B14F
trustbank|Trust Bank|trust|SG|N|0EAEEF
gxs|GXS Bank|gxs|SG|N|FF5A60
maybank|Maybank|malayan banking;maybank2u|MY|B|FFC72C
cimb|CIMB Bank|cimb|MY|B|7A0019
publicbank|Public Bank|public bank|MY|B|E31E24
rhb|RHB Bank|rhb|MY|B|0072BC
hongleong|Hong Leong Bank|hlb|MY|B|D6202A
tngewallet|Touch 'n Go eWallet|tng;touch n go|MY|W|005ABB
boost|Boost|boost wallet|MY|W|E4002B
scb|SCB|siam commercial bank;scb easy|TH|B|4E2E7F
kbank|Kasikornbank|kbank;kplus|TH|B|138F2D
bangkokbank|Bangkok Bank|bbl|TH|B|1E4598
krungthai|Krungthai Bank|ktb;krungthai|TH|B|00A5E3
ttb|ttb|tmbthanachart|TH|B|0A4EA0
promptpay|PromptPay|prompt pay|TH|W|1B3D6D
truemoney|TrueMoney|true money|TH|W|FF8200
bca|BCA|bank central asia;mybca|ID|B|0060AF
mandiri|Bank Mandiri|mandiri;livin|ID|B|003D79
bri|BRI|bank rakyat indonesia;brimo|ID|B|00529C
bni|BNI|bank negara indonesia|ID|B|F15A23
cimbniaga|CIMB Niaga|niaga|ID|B|7A0019
gopay|GoPay|go pay;gojek|ID|W|00AA13
ovo|OVO|ovo wallet|ID|W|4C3494
dana|DANA|dana wallet|ID|W|118EEA
shopeepay|ShopeePay|shopee pay|ID|W|EE4D2D
linkaja|LinkAja|link aja|ID|W|E31E24
kredivo|Kredivo|kredivo paylater|ID|L|0075FF
bdo|BDO Unibank|bdo|PH|B|0B3C8D
bpi|BPI|bank of the philippine islands|PH|B|B3282D
metrobankph|Metrobank|metro bank philippines|PH|B|0A3B7D
unionbankph|UnionBank Philippines|union bank ph|PH|B|F37021
gcash|GCash|g cash|PH|W|007CFF
maya|Maya|paymaya|PH|W|1AD18C
vietcombank|Vietcombank|vcb|VN|B|007A3D
techcombank|Techcombank|tcb|VN|B|E4002B
bidv|BIDV|bank for investment and development|VN|B|00805D
vietinbank|VietinBank|vietin|VN|B|0066B3
mbbank|MB Bank|military bank|VN|B|0D3C8F
momo|MoMo|mo mo|VN|W|A50064
zalopay|ZaloPay|zalo pay|VN|W|0068FF
hangseng|Hang Seng Bank|hang seng|HK|B|1D7A4B
bochk|Bank of China (Hong Kong)|boc hk|HK|B|A71D31
octopus|Octopus|octopus card|HK|W|E50012
payme|PayMe|pay me|HK|W|D6202A
zabank|ZA Bank|za bank|HK|N|1D1D1D
ctbc|CTBC Bank|ctbc|TW|B|00A5A8
cathay|Cathay United Bank|cathay|TW|B|006C3B
esunbank|E.SUN Bank|esun|TW|B|00A19B
taishin|Taishin Bank|taishin|TW|B|D6202A
jkopay|JKOPAY|jko pay|TW|W|E60012
commbank|Commonwealth Bank|commbank;cba;cba australia|AU|B|FFCC00
westpac|Westpac|westpac au|AU|B|D5002B
anz|ANZ|australia and new zealand banking|AU|B|007DBA
nab|NAB|national australia bank|AU|B|C00000
macquarie|Macquarie Bank|macquarie|AU|B|1D1D1B
ingaustralia|ING Australia|ing direct|AU|N|FF6200
up|Up|up bank|AU|N|FF7A64
bendigo|Bendigo Bank|bendigo|AU|B|A6192E
suncorp|Suncorp Bank|suncorp|AU|B|00A0A0
stgeorge|St.George Bank|st george|AU|B|78BE20
bankwest|Bankwest|bank west|AU|B|F26B21
ubank|ubank|u bank|AU|N|C8102E
afterpay|Afterpay|after pay|AU|L|B2FCE4
zip|Zip|zip pay;zip money|AU|L|AA8EFF
humm|humm|flexigroup|AU|L|F37021
eftpos|EFTPOS|eftpos australia|AU|X|003A70
asb|ASB Bank|asb|NZ|B|FFCC00
bnz|BNZ|bank of new zealand|NZ|B|003A70
kiwibank|Kiwibank|kiwi bank|NZ|B|7AB800
westpacnz|Westpac New Zealand|westpac nz|NZ|B|D5002B
anznz|ANZ New Zealand|anz nz|NZ|B|007DBA
nubank|Nubank|nu;nu pagamentos|BR|N|820AD1
itau|Itau|itau unibanco|BR|B|EC7000
bradesco|Bradesco|bradesco bank|BR|B|CC092F
bancodobrasil|Banco do Brasil|bb;banco brasil|BR|B|FAE128
caixa|Caixa Economica Federal|caixa;cef|BR|B|005CA9
santanderbr|Santander Brasil|santander brasil|BR|B|EC0000
bancointer|Banco Inter|inter|BR|N|FF7A00
c6bank|C6 Bank|c6|BR|N|242424
picpay|PicPay|pic pay|BR|W|11C76F
mercadopago|Mercado Pago|mercadopago;mp|AR|W|00B1EA
pix|Pix|pix bcb|BR|W|32BCAD
btgpactual|BTG Pactual|btg|BR|B|0A2A5E
xpinvest|XP Investimentos|xp|BR|I|1D1D1B
pagbank|PagBank|pagseguro;pag bank|BR|N|41B64B
neon|Neon|banco neon|BR|N|00DFFF
elo|Elo|elo card|BR|X|000000
bbvamexico|BBVA Mexico|bancomer;bbva mx|MX|B|004481
banorte|Banorte|grupo financiero banorte|MX|B|EB0029
banamex|Banamex|citibanamex;citi mexico|MX|B|0072CE
santandermexico|Santander Mexico|santander mx|MX|B|EC0000
hsbcmexico|HSBC Mexico|hsbc mx|MX|B|DB0011
scotiabankmx|Scotiabank Mexico|scotia mx|MX|B|EC111A
nubankmx|Nu Mexico|nu mx|MX|N|820AD1
stori|Stori|stori card|MX|C|FF5A5F
klar|Klar|klar card|MX|N|1D1D1D
spei|SPEI|spei mexico|MX|W|006847
uala|Uala|uala bank|AR|N|1E3DDB
galicia|Banco Galicia|galicia|AR|B|F26B21
bancomacro|Banco Macro|macro|AR|B|0E4C92
brubank|Brubank|bru bank|AR|N|4E2A84
belo|Belo|belo app|AR|K|1D1D1B
lemoncash|Lemon Cash|lemon|AR|K|00E676
bancodechile|Banco de Chile|banco chile|CL|B|002E6D
bancoestado|BancoEstado|banco estado|CL|B|F57C00
bci|BCI|banco de credito e inversiones|CL|B|0072BC
bancolombia|Bancolombia|bancolombia|CO|B|FDDA24
davivienda|Davivienda|davi|CO|B|ED1C27
nequi|Nequi|nequi colombia|CO|W|DA0081
daviplata|Daviplata|davi plata|CO|W|ED1C27
bcp|BCP|banco de credito del peru|PE|B|0A4EA2
interbank|Interbank|interbank peru|PE|B|00A650
bbvaperu|BBVA Peru|bbva pe|PE|B|004481
yape|Yape|yape peru|PE|W|742384
plin|Plin|plin peru|PE|W|00D1C1
"""
