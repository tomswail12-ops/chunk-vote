// Pixel icons, drawn for this app. One character is one pixel; "c" takes the colour of the text around it.
const INK = { c: 'currentColor', w: '#f6efdc', k: '#1b1d29', r: '#ff6b57', R: '#b93020', g: '#7ed04f', G: '#4d9a35', y: '#ffd23f', Y: '#d39a16', b: '#5ce1da', B: '#3b7fd4', p: '#b678f0', P: '#6b3fa8', s: '#a9afbb', S: '#666c7a', n: '#b9855a', N: '#7a5233' };
const ART = {
  play: `............ ..cc........ ..cccc...... ..cccccc.... ..cccccccc.. ..cccccccccc ..cccccccccc ..cccccccc.. ..cccccc.... ..cccc...... ..cc........ ............`,
  gifts: `..rrr..rrr.. .r..rr..r... .r...rr..r.. ..rrrrrrr... yyyyyrryyyyy yyyyyrryyyyy .YYYYrrYYYY. .yyyyrryyyy. .yyyyrryyyy. .yyyyrryyyy. .YYYYRRYYYY. ............`,
  chat: `............ .wwwwwwwwww. wwwwwwwwwwww wwkkwkkwkkww wwkkwkkwkkww wwwwwwwwwwww wwwwwwwwwwww .wwwwwwwwww. ..www....... ..ww........ ..w......... ............`,
  wheel: `....wwww.... ..wwrrggww.. .wrrrrgggww. .wrrrrggggw. wyyrrrggbbbw wyyyykkbbbbw wyyyykkbbbbw wyyypprrbbbw .wpppprrrrw. .wwppprrrww. ..wwpprrww.. ....wwww....`,
  sounds: `......c..... .....cc...c. ....ccc.c..c .cccccc..c.c .cccccc..c.c .cccccc..c.c .cccccc..c.c .cccccc..c.c ....ccc.c..c .....cc...c. ......c..... ............`,
  layout: `cccccccccccc c..........c c.yyyyyyyy.c c.yyyyyyyy.c c..........c c.bbbb.....c c.bbbb..rr.c c.......rr.c c..........c cccccccccccc ....cccc.... ..cccccccc..`,
  settings: `....cccc.... .cc.cccc.cc. .cccccccccc. ..cccccccc.. cccc....cccc ccc......ccc ccc......ccc cccc....cccc ..cccccccc.. .cccccccccc. .cc.cccc.cc. ....cccc....`,
  check: `............ ..........cc .........ccc ........ccc. .......ccc.. cc....ccc... ccc..ccc.... .cccccc..... ..cccc...... ...cc....... ............ ............`,
  trash: `....cccc.... .cccccccccc. .cccccccccc. ............ ..cccccccc.. ..c.cc.c.c.. ..c.cc.cc... ..c.c..c.c.. ..c.cc.c.c.. ..cccccccc.. ..cccccccc.. ............`,
  search: `............ ...cccc..... ..c....c.... .c......c... .c......c... .c......c... .c......c... ..c....c.... ...ccccccc.. .......cccc. ........ccc. .........c..`,
  update: `............ .....cc..... .....cc..... .....cc..... .....cc..... ..cccccccc.. ...cccccc... ....cccc.... .....cc..... cc........cc cccccccccccc cccccccccccc`,
  warn: `.....yy..... .....yy..... ....yyyy.... ....ykky.... ...yykkyy... ...yykkyy... ..yyykkyyy.. ..yyyyyyyy.. .yyyykkyyyy. .yyyykkyyyy. yyyyyyyyyyyy YYYYYYYYYYYY`,
  // actions
  nuke: `....yyyy.... ..yyyyyyyy.. .yyrryyrryy. yyrrrrrrrryy yyrrrrrrrryy .yyRrrrrRyy. ...yRrrRy... ....yrry.... ....yrry.... ...yyrryy... ..yyyrryyy.. .yyyyrryyyy.`,
  blackhole: `....pppp.... ..ppPPPPpp.. .pPPkkkkPPp. .pPkkkkkkPp. pPkkkkkkkkPp pPkkkwwkkkPp pPkkkwwkkkPp pPkkkkkkkkPp .pPkkkkkkPp. .pPPkkkkPPp. ..ppPPPPpp.. ....pppp....`,
  air_chunk: `ww.ww.ww.www w..........w ............ w..........w w..........w ............ w..........w w..........w ............ w..........w w..........w www.ww.ww.ww`,
  set_block: `....yyyy.... ..yyyyyyyy.. yyyyyyyyyyyy YYyyyyyyyynn YYYYyyyynnnn YYYYYYnnnnnn YYYYYYnnnnnn YYYYYYnnnnnn YYYYYYnnnnnn ..YYYYnnnn.. ....YYnn.... ............`,
  mob: `.gg......gg. .gGg....gGg. ..gggggggg.. .gggggggggg. .gwwggggwwg. .gkwggggkwg. .gggggggggg. .ggkkkkkkgg. .ggkwkkwkgg. ..gggggggg.. ...GG..GG... ...GG..GG...`,
  end: `...pppppp... ..pppppppp.. .ppPPPPPPpp. .ppPkkkkPpp. .ppPkwkkPpp. .ppPkkkkPpp. .ppPkkkkPpp. .ppPkkwkPpp. .ppPkkkkPpp. .ppPkkkkPpp. .ppPPPPPPpp. .pppppppppp.`,
  bag: `....NNNN.... ...N....N... ..nnnnnnnn.. .nnnnnnnnnn. .nNNNNNNNNn. .nnnnyynnnn. .nnnnyynnnn. .nnnnnnnnnn. .nNnnnnnnNn. .nNnnnnnnNn. .nnnnnnnnnn. ..NNNNNNNN..`,
  jail: `ssssssssssss SSSSSSSSSSSS .ss..ss..ss. .ss..ss..ss. .ss..ss..ss. .ss..ss..ss. .ss..ss..ss. .ss..ss..ss. .ss..ss..ss. .ss..ss..ss. ssssssssssss SSSSSSSSSSSS`,
  flashbang: `.....ww..... .w...ww...w. ..w......w.. ....wwww.... ...wwyyww... ww.wyyyyw.ww ww.wyyyyw.ww ...wwyyww... ....wwww.... ..w......w.. .w...ww...w. .....ww.....`,
  tnt_rain: `......yy.... .....y.yr... .....s...... ...rrrrrr... ..rrrrrrrr.. .rwwrrrrrrr. .rwrrrrrrrr. .rrrrrrrrrR. .rrrrrrrrRR. ..rrrrrrRR.. ...RRRRRR... ............`,
  anvil_rain: `............ ssssssssssss SssssssssssS .SSssssssSS. ....ssss.... ....SssS.... ....SssS.... ...SssssS... ..ssssssss.. .ssssssssss. .SSSSSSSSSS. ............`,
  arrow_rain: `.......sssss ........ssss ........nsss .......n.sss ......n...ss .....n.....s ....n....... .w.n........ .ww......... wwww........ .www........ ..w.........`,
  tiny: `ww........ww www......www .www....www. ..wwww.www.. ....w..w.... ...ww..ww... ....yyyy.... ....yyyy.... ....yyyy.... ....Y..Y.... ............ ............`,
  giant: `....yyyy.... ....yyyy.... ....yyyy.... ..yyyyyyyy.. .yyyyyyyyyy. .y.yyyyyy.y. .y.yyyyyy.y. ...yyyyyy... ...yy..yy... ...yy..yy... ...yy..yy... ..YYY..YYY..`,
  lightning: `......yyyy.. .....yyyy... ....yyyy.... ...yyyy..... ..yyyyyyyy.. ..yyyyyyy... .....yyy.... ....yyy..... ....yy...... ...yy....... ...y........ ............`,
  cobweb: `w....ww....w .w...ww...w. ..wwwwwwww.. ..ww.ww.ww.. ..w.wwww.w.. wwwwwwwwwwww wwwwwwwwwwww ..w.wwww.w.. ..ww.ww.ww.. ..wwwwwwww.. .w...ww...w. w....ww....w`,
  half_heart: `..rrr..SSS.. .rrrrrkSSSS. rwwrrrkSSSSS rwrrrrkSSSSS rrrrrrkSSSSS rrrrrrkSSSSS .rrrrrkSSSS. ..rrrrkSSS.. ...rrrkSS... ....rrkS.... .....rk..... ............`,
  heal: `..rrr..rrr.. .rrrrrrrrrr. rwwrrrrrrrrr rwrrrrrrrrrr rrrrrrrrrrrr rrrrrrrrrrrr .rrrrrrrrrR. ..rrrrrrRR.. ...rrrrRR... ....rrRR.... .....RR..... ............`,
  bad_effect: `....nnnn.... .....ww..... ....w..w.... ....w..w.... ...w....w... ..wggggggw.. .wggggkgggw. .wgwggggggw. .wgggggkggw. .wGgggggGGw. ..wGGGGGGw.. ...wwwwww...`,
  good_effect: `....nnnn.... .....ww..... ....w..w.... ....w..w.... ...w....w... ..wrrrrrrw.. .wrrrrwrrrw. .wrwrrrrrrw. .wrrrrrwrrw. .wRrrrrrRRw. ..wRRRRRRw.. ...wwwwww...`,
  random_tp: `............ ..bbbbbb.... .bb....bb..b bb......bb.b b....pp..bbb b...pppp.bbb ....pppp.... bbb..pp....b bbb.......bb b.bb.....bb. b...bbbbbb.. ............`,
  launch: `.....ww..... ....wwww.... ....wwww.... ...wwbbww... ...wwbbww... ...wwwwww... ..rwwwwwwr.. .rrwwwwwwrr. .rr.wwww.rr. ....yyyy.... .....yy..... .....y......`,
  night: `....wwww.... ..wwww...... .wwww....... .www........ wwww........ wwww........ wwwww....... wwwwww.....w .wwwwwwwwww. .wwwwwwwww.. ..wwwwwww... ....www.....`,
  godkit: `............ y....yy....y yy..yyyy..yy yyy.yyyy.yyy yyyyyyyyyyyy yyyyyyyyyyyy yryyybbyyyry yyyyybbyyyyy .yyyyyyyyyy. .YYYYYYYYYY. .yyyyyyyyyy. ............`,
  extra_hearts: `..yyy..yyy.. .yyyyyyyyyy. ywwyyyyyyyyy ywyyywwyyyyy yyyyywwyyyyy yyywwwwwwyyy .yywwwwwwyY. ..yyywwyYY.. ...yywwYY... ....yyYY.... .....YY..... ............`,
  diamond_rain: `............ ..bbbbbbbb.. .bwwbbbbbbb. bwwbbbbbbbbb bbbbbbbbbbbb .bbbbbbbbbB. ..bbbbbbBB.. ...bbbbBB... ....bbBB.... .....BB..... ............ ............`,
  xp: `............ ....gggg.... ..gggggggg.. .ggwwgggggg. .gwwgggyggg. .gwgggyyygg. .ggggyyyggg. .gggyyygggG. .ggggyggGGG. ..GggggGGG.. ....GGGG.... ............`,
  home: `.....rr..... ....rrrr.... ...rrrrrr... ..rrrrrrrr.. .rrrrrrrrrr. rrrrrrrrrrrr ..nnnnnnnn.. ..nwwnnNNn.. ..nwwnnNNn.. ..nnnnnNNn.. ..nnnnnNNn.. ............`,
};
Object.assign(ART, { give: ART.gifts, clear_inventory: ART.bag, shuffle_inventory: ART.bag, drop_inventory: ART.bag });

/** An icon as an svg element, decorative by default. */
export function icon(name, className = 'icon') {
  const ns = 'http://www.w3.org/2000/svg', svg = document.createElementNS(ns, 'svg');
  svg.setAttribute('viewBox', '0 0 12 12'); svg.setAttribute('class', className); svg.setAttribute('aria-hidden', 'true');
  const paths = {};
  (ART[name] ?? ART.set_block).split(/\s+/).forEach((row, y) => {
    for (let x = 0; x < row.length;) { const c = row[x]; let n = 1; while (row[x + n] === c) n++; if (c !== '.') paths[c] = `${paths[c] ?? ''}M${x} ${y}h${n}v1h-${n}z`; x += n; }
  });
  for (const [c, d] of Object.entries(paths)) { const p = document.createElementNS(ns, 'path'); p.setAttribute('d', d); p.setAttribute('fill', INK[c]); svg.append(p); }
  return svg;
}
export const iconNames = Object.keys(ART);
