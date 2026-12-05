// Curated sources for the bundled open-license library.
// Rule: only CC0, public domain, or SIL OFL 1.1 material. Nothing else is accepted.

/** [folder in github.com/google/fonts/ofl, kind]. Non-OFL families are rejected at fetch time. */
export const FONT_CANDIDATES = [
  // Modern UI sans
  ['inter', 'sans'], ['manrope', 'sans'], ['sora', 'sans'], ['outfit', 'sans'], ['plusjakartasans', 'sans'],
  ['dmsans', 'sans'], ['urbanist', 'sans'], ['lexend', 'sans'], ['figtree', 'sans'], ['onest', 'sans'],
  ['albertsans', 'sans'], ['bevietnampro', 'sans'], ['publicsans', 'sans'], ['worksans', 'sans'], ['redhatdisplay', 'sans'],
  ['spacegrotesk', 'sans'], ['syne', 'sans'], ['unbounded', 'sans'], ['epilogue', 'sans'], ['bricolagegrotesque', 'sans'],
  ['instrumentsans', 'sans'], ['hankengrotesk', 'sans'], ['schibstedgrotesk', 'sans'], ['familjengrotesk', 'sans'], ['gabarito', 'sans'],
  ['rethinksans', 'sans'], ['wixmadefordisplay', 'sans'], ['readexpro', 'sans'], ['archivo', 'sans'], ['barlow', 'sans'],
  ['kumbhsans', 'sans'], ['poppins', 'sans'], ['montserrat', 'sans'], ['raleway', 'sans'], ['jost', 'sans'],
  ['karla', 'sans'], ['rubik', 'sans'], ['mulish', 'sans'], ['geologica', 'sans'], ['sen', 'sans'],
  // Rounded
  ['nunito', 'rounded'], ['quicksand', 'rounded'], ['comfortaa', 'rounded'], ['fredoka', 'rounded'], ['varelaround', 'rounded'],
  ['baloo2', 'rounded'], ['nunitosans', 'rounded'], ['mplusrounded1c', 'rounded'], ['mavenpro', 'rounded'], ['dosis', 'rounded'],
  // Editorial serif
  ['fraunces', 'serif'], ['playfairdisplay', 'serif'], ['lora', 'serif'], ['cormorantgaramond', 'serif'], ['ebgaramond', 'serif'],
  ['instrumentserif', 'serif'], ['dmserifdisplay', 'serif'], ['newsreader', 'serif'], ['sourceserif4', 'serif'], ['librecaslontext', 'serif'],
  ['bodonimoda', 'serif'], ['gloock', 'serif'], ['youngserif', 'serif'], ['literata', 'serif'], ['crimsonpro', 'serif'],
  ['spectral', 'serif'], ['marcellus', 'serif'], ['cinzel', 'serif'], ['italiana', 'serif'], ['abrilfatface', 'serif'],
  ['yesevaone', 'serif'], ['prata', 'serif'], ['gildadisplay', 'serif'], ['bellefair', 'serif'], ['cormorant', 'serif'],
  ['librebodoni', 'serif'], ['notoserifdisplay', 'serif'], ['rozhaone', 'serif'], ['vollkorn', 'serif'], ['merriweather', 'serif'],
  ['bitter', 'serif'], ['zillaslab', 'serif'], ['ibmplexserif', 'serif'], ['cardo', 'serif'], ['forum', 'serif'],
  // Monospace
  ['jetbrainsmono', 'mono'], ['ibmplexmono', 'mono'], ['spacemono', 'mono'], ['firacode', 'mono'], ['dmmono', 'mono'],
  ['robotomono', 'mono'], ['redhatmono', 'mono'], ['martianmono', 'mono'], ['azeretmono', 'mono'], ['sono', 'mono'],
  ['courierprime', 'mono'], ['inconsolata', 'mono'], ['sharetechmono', 'mono'], ['anonymouspro', 'mono'],
  // Display / character
  ['orbitron', 'display'], ['audiowide', 'display'], ['righteous', 'display'], ['pacifico', 'display'], ['caveat', 'display'],
  ['lobster', 'display'], ['bebasneue', 'display'], ['anton', 'display'], ['archivoblack', 'display'], ['staatliches', 'display'],
  ['limelight', 'display'], ['bungee', 'display'], ['russoone', 'display'], ['michroma', 'display'], ['exo2', 'display'],
  ['monoton', 'display'], ['yellowtail', 'display'], ['shadowsintolight', 'display'], ['majormonodisplay', 'display'], ['megrim', 'display'],
];

// ---- Wallpaper search plans -------------------------------------------------------------
// Each plan entry: search query, how many usable results to keep from it.

export const MET_PLAN = [
  { q: 'landscape', highlight: true, take: 6 },
  { q: 'sea', highlight: true, take: 4 },
  { q: 'mountain', highlight: true, take: 4 },
  { q: 'flowers', highlight: true, take: 4 },
  { q: 'moon', take: 3 }, { q: 'river', take: 3 }, { q: 'snow', take: 3 }, { q: 'cypress', take: 3 },
  { q: 'wave', take: 3 }, { q: 'sunset', take: 3 }, { q: 'garden', take: 3 }, { q: 'clouds', take: 3 },
  { q: 'night', take: 3 }, { q: 'winter landscape', take: 3 }, { q: 'autumn', take: 3 }, { q: 'lake', take: 3 },
  { q: 'harbor', take: 3 }, { q: 'Mount Fuji', take: 3 }, { q: 'bamboo', take: 2 }, { q: 'crane', take: 2 },
  { q: 'pine', take: 2 }, { q: 'bridge', take: 2 }, { q: 'storm', take: 2 }, { q: 'meadow', take: 2 },
  { q: 'bay', take: 2 }, { q: 'island', take: 2 }, { q: 'waterfall', take: 2 }, { q: 'sky', take: 3 },
];

export const AIC_PLAN = [
  { q: 'landscape', take: 5 }, { q: 'sea', take: 4 }, { q: 'mountain', take: 3 }, { q: 'moon', take: 2 },
  { q: 'river', take: 3 }, { q: 'snow', take: 3 }, { q: 'flowers', take: 3 }, { q: 'garden', take: 3 },
  { q: 'night', take: 3 }, { q: 'sky', take: 3 }, { q: 'water lilies', take: 2 }, { q: 'sunset', take: 3 },
  { q: 'harbor', take: 3 }, { q: 'wave', take: 2 }, { q: 'forest', take: 3 }, { q: 'winter', take: 3 },
];

export const CLEVELAND_PLAN = [
  { q: 'landscape', type: 'Painting', take: 5 }, { q: 'sea', type: 'Painting', take: 3 },
  { q: 'mountain', type: 'Painting', take: 3 }, { q: 'flowers', type: 'Painting', take: 3 },
  { q: 'night', type: 'Painting', take: 2 }, { q: 'snow', type: 'Painting', take: 2 },
  { q: 'river', type: 'Painting', take: 3 }, { q: 'sky', type: 'Painting', take: 2 },
  { q: 'garden', type: 'Painting', take: 2 }, { q: 'moon', type: 'Print', take: 2 },
  { q: 'wave', type: 'Print', take: 2 }, { q: 'landscape', type: 'Print', take: 3 },
];

export const SMK_PLAN = [
  { q: 'landscape', take: 5 }, { q: 'landskab', take: 4 }, { q: 'sea', take: 3 }, { q: 'hav', take: 3 },
  { q: 'coast', take: 3 }, { q: 'moon', take: 2 }, { q: 'forest', take: 3 }, { q: 'skov', take: 2 },
  { q: 'winter', take: 2 }, { q: 'flowers', take: 3 }, { q: 'sky', take: 2 }, { q: 'harbour', take: 2 },
  { q: 'mountain', take: 2 }, { q: 'sunset', take: 2 }, { q: 'river', take: 2 }, { q: 'Skagen', take: 3 },
];

export const NASA_PLAN = [
  { q: 'Cassini Saturn rings', take: 3 }, { q: 'Juno Jupiter', take: 3 }, { q: 'Earthrise Apollo', take: 2 },
  { q: 'Earth at night', take: 2 }, { q: 'aurora from space', take: 2 }, { q: 'Mars panorama Curiosity', take: 2 },
  { q: 'nebula Spitzer', take: 2 }, { q: 'Sun solar flare SDO', take: 2 }, { q: 'Chandra galaxy', take: 2 },
  { q: 'Pluto New Horizons', take: 2 }, { q: 'Saturn moon Titan', take: 2 }, { q: 'Earth from ISS', take: 3 },
  { q: 'comet', take: 2 }, { q: 'Europa Jupiter moon', take: 1 },
];

// ---- Content filters --------------------------------------------------------------------
// Keeps wallpapers calm and universal: no portraits, nudity, religious iconography, or violence.

export const TITLE_EXCLUDE =
  /(portrait|madonna|virgin|saint\b|st\.|christ|crucifix|nude|bather|bacchus|venus|skeleton|death|battle|massacre|execution|martyr|lamentation|annunciation|nativity|apostle|pope|bishop|king\b|queen\b|emperor|self-?portrait|figure|armor|weapon|sword|skull|woman|women|girl|\bboy|lady|ladies|gentleman|child|children|baby|mother|bride|dancer|musician|actor|courtesan|geisha|beauty|kimono|robe|costume|\bbox\b|\blid\b|bowl|\bcup\b|dish|plate|mask|mummy|coffin|sarcophagus|amulet|wall painting|fresco|perseus|andromeda|amitabha|buddha|bodhisattva|quixote|\blance\b|witchcraft|trade card|design for|specimen|tiger|escapade|repairs|vauxhall|fish market|cleopatra)/i;

export const TAG_EXCLUDE = new Set([
  'Nudes', 'Nude', 'Death', 'Skeletons', 'Violence', 'War', 'Crucifixion', 'Christ',
  'Virgin Mary', 'Saints', 'Portraits', 'Self-portraits', 'Skulls', 'Weapons',
]);

export const SUBJECT_EXCLUDE =
  /(nude|portrait|religio|christian|saint|death|\bwar\b|violence|biblical|myth|crucif)/i;

// Skip NASA photos that are about people, events, hardware or anniversaries rather than scenery.
export const NASA_TITLE_EXCLUDE =
  /(anniversary|history of|hangout|stowed|camera|lens|crew|astronaut|press|conference|briefing|\bteam\b|facility|launch|rocket|engine|\btest\b|logo|poster|propeller|aircraft|plane\b|hangar|visit|ceremony|interview|award|employee|\bfans?\b|^iss\d|^[a-z]{2,4}\d{4,})/i;

export const NASA_CENTERS = new Set([
  'JPL', 'GSFC', 'MSFC', 'JSC', 'HQ', 'ARC', 'KSC', 'GRC', 'LARC', 'AFRC', 'SSC', 'SMD',
]);

// NASA media is public domain unless a third party owns it. Skip anything that credits others.
export const NASA_TEXT_EXCLUDE =
  /(\bESA\b|\bCSA\b|European|copyright|©|Getty|AP Photo|Reuters|courtesy of (?!NASA)|\bJAXA\b|\bROSCOSMOS\b)/i;
