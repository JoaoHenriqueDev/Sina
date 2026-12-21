/*
 * Sina no celular, em JavaScript, para a demo. Cópia fiel do app (manter em sincronia):
 *   ScamRules.kt      -> regras com ID (fortes alertam junto com a IA; fracas só mandam para a nuvem)
 *   DomainCheck.kt    -> sites oficiais e imitação de marca
 *   LocalFilter.kt    -> filtro com IA (TF-IDF + regressão logística), mesmo filter-model.json do APK
 *   DecisionPolicy.kt -> alerta na hora / nuvem decide / fica no celular
 */
(function (root) {
  'use strict';

  // ---------- LocalFilter.normalize / features / risco ----------
  const SPACES = new Set([9, 10, 11, 12, 13, 28, 29, 30, 31, 32, 0x85, 0xA0, 0x1680,
    0x2000, 0x2001, 0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007, 0x2008, 0x2009, 0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000]);

  function normalize(text) {
    const semMarcas = text.normalize('NFD').replace(/\p{Mn}/gu, '').toLowerCase();
    let out = '';
    for (const ch of semMarcas) {
      const cp = ch.codePointAt(0);
      out += cp >= 48 && cp <= 57 ? '0' : SPACES.has(cp) ? ' ' : ch;
    }
    return out.split(' ').filter(Boolean).join(' ');
  }

  function features(text) {
    const norm = normalize(text);
    const words = norm ? norm.split(' ') : [];
    const out = [];
    for (const w of words) out.push('w:' + w);
    for (let i = 0; i < words.length - 1; i++) out.push('w:' + words[i] + ' ' + words[i + 1]);
    for (const w of words) {
      const cps = Array.from(' ' + w + ' '); // por código Unicode, nunca UTF-16
      for (let n = 2; n <= 5; n++) for (let i = 0; i + n <= cps.length; i++) out.push('c:' + cps.slice(i, i + n).join(''));
    }
    return out;
  }

  const sigmoid = z => z >= 0 ? 1 / (1 + Math.exp(-z)) : Math.exp(z) / (1 + Math.exp(z));

  function filtro(model) {
    const index = new Map(model.vocab.map((t, i) => [t, i]));
    return {
      limiar: model.limiar,
      limiarAlerta: typeof model.limiar_alerta === 'number' ? model.limiar_alerta : null,
      risco(texto) {
        const counts = new Map(); // ordem de primeira aparição, igual ao Kotlin e ao Python
        for (const f of features(texto)) {
          const i = index.get(f);
          if (i !== undefined) counts.set(i, (counts.get(i) || 0) + 1);
        }
        const idx = [], vals = [];
        for (const [i, c] of counts) { idx.push(i); vals.push((1 + Math.log(c)) * model.idf[i]); }
        let sq = 0;
        for (const v of vals) sq += v * v;
        const norm = Math.sqrt(sq);
        let z = model.intercept;
        if (norm > 0) for (let j = 0; j < idx.length; j++) z += model.coef[idx[j]] * (vals[j] / norm);
        return sigmoid(z);
      },
    };
  }

  // ---------- DomainCheck ----------
  const SUFIXOS_DUPLOS = new Set(['com.br', 'net.br', 'org.br', 'gov.br', 'edu.br', 'jus.br', 'leg.br', 'mil.br', 'mp.br', 'def.br', 'app.br',
    'art.br', 'blog.br', 'eco.br', 'emp.br', 'ind.br', 'inf.br', 'log.br', 'tec.br', 'srv.br', 'com.co', 'co.uk']);
  const HOSPEDAGEM = new Set(['blogspot.com', 'wixsite.com', 'wix.com', 'github.io', 'vercel.app', 'netlify.app', 'web.app', 'firebaseapp.com',
    'herokuapp.com', 'glitch.me', 'weebly.com', 'wordpress.com', '000webhostapp.com', 'pages.dev', 'workers.dev',
    'onrender.com', 'repl.co', 'sites.google.com', 'carrd.co', 'linktr.ee', 'squarespace.com', 'webnode.page']);
  const SUFIXOS_OFICIAIS = new Set(['gov.br', 'jus.br', 'leg.br', 'mil.br', 'mp.br', 'def.br']);
  const OFICIAIS = new Set(['bb.com.br', 'bancodobrasil.com.br', 'caixa.gov.br', 'itau.com.br', 'itau.com', 'bradesco.com.br',
    'santander.com.br', 'nubank.com.br', 'nu.com.br', 'bancointer.com.br', 'inter.co', 'c6bank.com.br',
    'sicredi.com.br', 'sicoob.com.br', 'banrisul.com.br', 'bancopan.com.br', 'original.com.br', 'neon.com.br',
    'picpay.com', 'mercadopago.com.br', 'mercadolivre.com.br', 'mercadolibre.com', 'pagbank.com.br',
    'pagseguro.com.br', 'pagseguro.uol.com.br', 'correios.com.br', 'magazineluiza.com.br', 'magalu.com',
    'americanas.com.br', 'casasbahia.com.br', 'shopee.com.br', 'shp.ee', 'amazon.com.br', 'amazon.com',
    'netflix.com', 'whatsapp.com', 'wa.me', 'serasa.com.br', 'serasaexperian.com.br', 'vivo.com.br',
    'claro.com.br', 'tim.com.br', 'oi.com.br', 'ifood.com.br', 'uber.com', '99app.com', 'google.com',
    'apple.com', 'microsoft.com', 'detran.sp.gov.br', 'sabesp.com.br', 'enel.com.br', 'cpfl.com.br']);
  const MARCAS = new Set(['bradesco', 'itau', 'santander', 'caixa', 'nubank', 'bancodobrasil', 'correios', 'mercadolivre',
    'mercadopago', 'picpay', 'pagbank', 'pagseguro', 'sicredi', 'sicoob', 'c6bank', 'bancointer', 'banrisul',
    'serasa', 'detran', 'receita', 'inss', 'govbr', 'gov', 'magalu', 'magazineluiza', 'americanas', 'shopee',
    'amazon', 'netflix', 'whatsapp', 'ifood', 'sabesp', 'enel', 'cpfl', 'vivo', 'claro']);
  const MARCAS_LONGAS = ['bradesco', 'santander', 'nubank', 'bancodobrasil', 'correios', 'mercadolivre', 'mercadopago', 'picpay',
    'pagbank', 'pagseguro', 'sicredi', 'sicoob', 'c6bank', 'bancointer', 'banrisul', 'magazineluiza',
    'americanas', 'shopee', 'netflix', 'whatsapp', 'sabesp'];

  const hosts = t => [...t.matchAll(/\[LINK:([^\]\s]+)]/g)].map(m => m[1].toLowerCase());

  function registravel(host) {
    const p = host.toLowerCase().replace(/\.+$/, '').replace(/^www\./, '').split('.').filter(Boolean);
    if (p.length <= 2) return p.join('.');
    const u2 = p.slice(-2).join('.'), u3 = p.slice(-3).join('.');
    if (SUFIXOS_DUPLOS.has(u2) || HOSPEDAGEM.has(u2)) return u3;
    if (HOSPEDAGEM.has(u3)) return p.slice(-4).join('.');
    return u2;
  }

  function distancia(a, b) {
    const d = Array.from({length: a.length + 1}, () => new Array(b.length + 1).fill(0));
    for (let i = 0; i <= a.length; i++) d[i][0] = i;
    for (let j = 0; j <= b.length; j++) d[0][j] = j;
    for (let i = 1; i <= a.length; i++) for (let j = 1; j <= b.length; j++) {
      d[i][j] = Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
      if (i > 1 && j > 1 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
    }
    return d[a.length][b.length];
  }

  const desfazTroca = s => s.normalize('NFD').replace(/\p{Mn}+/gu, '').toLowerCase()
    .replace(/0/g, 'o').replace(/1/g, 'i').replace(/3/g, 'e').replace(/4/g, 'a').replace(/5/g, 's')
    .replace(/7/g, 't').replace(/@/g, 'a').replace(/rn/g, 'm').replace(/vv/g, 'w');

  function imitaMarca(rotulo) {
    const limpo = desfazTroca(rotulo);
    const palavras = limpo.split(/[-_]/).filter(Boolean).concat(limpo.replace(/[-_]/g, ''));
    return palavras.some(p => MARCAS.has(p) || EXTRAS.marcas.has(p) || MARCAS_LONGAS.concat(EXTRAS.marcasLongas).some(m =>
      p.startsWith(m) || p.endsWith(m) ||
      (p.length >= m.length && p.length <= m.length + 1 && distancia(p, m) <= (m.length >= 9 ? 2 : 1))));
  }

  function avaliarDominio(host) {
    const h = host.toLowerCase().replace(/\.+$/, '').replace(/^www\./, '');
    const reg = registravel(h);
    const sufixo = reg.slice(reg.indexOf('.') + 1);
    if (OFICIAIS.has(reg) || SUFIXOS_OFICIAIS.has(sufixo) || SUFIXOS_OFICIAIS.has(reg)) return 'OFICIAL';
    if (h.split('.').some(x => x.startsWith('xn--'))) return 'IMITACAO';
    return h.split('.').slice(0, -1).some(imitaMarca) ? 'IMITACAO' : 'DESCONHECIDO';
  }

  // ---------- ScamRules ----------
  const negacao = /\b(nunca|nao|jamais|ninguem|nem|evite)\b/;
  const semNegacao = padrao => {
    const r = new RegExp(padrao, 'g');
    return n => [...n.matchAll(r)].some(m => !negacao.test(n.slice(Math.max(0, m.index - 60), m.index).split(/[.!?\n]/).pop()));
  };
  const re = padrao => { const r = new RegExp(padrao); return n => r.test(n); };
  const todos = (...ps) => { const rs = ps.map(p => new RegExp(p)); return n => rs.every(r => r.test(n)); };

  const DINHEIRO = String.raw`(\bpix\b|transfer\w*|transfir\w*|deposit\w*|\bpag(a|ar|ue|amento)\b|boleto|\[valor]|r\$|dinheiro|emprest\w*)`;
  const PEDIDO = String.raw`\b(envi\w*|mand\w*|me passa|passa|pass\w* pra mim|repass\w*|me fal\w*|me diz|diga|respond\w*|encaminhe|me encaminh\w*)\b`;
  const R = String.raw;
  const forte = (id, tipo, motivo, f) => ({id, forca: 'FORTE', tipo, motivo, f});
  const fraca = (id, tipo, motivo, f) => ({id, forca: 'FRACA', tipo, motivo, f});

  const SINAIS = {
    PIX_REQUEST: fraca('F-SINAL-PIX', 'OTHER', 'Fala de Pix, transferência ou pagamento'),
    CODE_REQUEST: fraca('F-SINAL-CODIGO', 'VERIFICATION_CODE', 'Fala de código ou senha'),
    SHORTENED_LINK: fraca('F-SINAL-ENCURTADO', 'PHISHING_LINK', 'Link encurtado esconde o site de verdade'),
  };

  const REGRAS = [
    forte('R-CONTA-SEGURA', 'FALSE_BANK', 'Pede para mover dinheiro para uma "conta segura": banco nunca faz isso',
      semNegacao(R`\bconta (segura|de seguranca|temporaria|protegida|cofre|reserva de protecao)\b`)),
    forte('R-CARTAO-RETIRADA', 'FALSE_BANK', 'Alguém vai buscar o cartão em casa: banco nunca recolhe cartão',
      semNegacao(R`\b(entreg\w*|retir\w*|recolh\w*|busc\w*)\b.{0,40}\bcart(ao|oes)\b.{0,80}\b(motoboy|portador|funcionario|mensageiro|agente|tecnico|entregador)\b|\b(motoboy|portador|funcionario|mensageiro|agente)\b.{0,60}\b(retir\w*|recolh\w*|busc\w*|pegar)\b.{0,30}\bcart(ao|oes)\b`)),
    forte('R-SENHA', 'FALSE_BANK', 'Pede a senha por mensagem: ninguém legítimo pede senha',
      semNegacao(R`(\b(informe|inform\w*|digit\w*|confirm\w*|${PEDIDO})\b.{0,30}\b(sua |a |tua )?senha\b)|\bsenha\b.{0,30}\b(me envi\w*|me mand\w*|me pass\w*|por aqui|por mensagem|pelo whats\w*|nesta conversa|para confirmar)\b`)),
    forte('R-REPASSAR-CODIGO', 'VERIFICATION_CODE', 'Pede o código que chegou por SMS: o SMS verdadeiro diz para não passar a ninguém',
      semNegacao(R`(\b(me envi\w*|me mand\w*|me pass\w*|pass\w* pra mim|repass\w*|me fal\w*|me diz|encaminhe|me encaminh\w*|respond\w* com|responda (essa|esta) mensagem com)\b.{0,40}\bcodigo\b)|(\bcodigo\b.{0,50}\b(me envi\w*|me mand\w*|me pass\w*|pass\w* pra mim|repass\w*|encaminhe|me encaminh\w*|me fal\w*|me diz|aqui no chat|aqui na conversa|pra mim|para mim|ao atendente|para o atendente)\b)`)),
    forte('R-NUMERO-NOVO-DINHEIRO', 'FALSE_RELATIVE', 'Diz que trocou de número ou perdeu o celular e pede dinheiro',
      todos(R`\b(troquei de (numero|celular|chip)|mudei de numero|(meu )?numero novo|novo numero|perdi (o|meu) (celular|telefone)|(celular|telefone) (quebrou|caiu|foi roubado|roubad\w*)|roubaram (o|meu) (celular|telefone)|to sem celular|estou sem celular|sem (o )?app do banco|usando o (celular|telefone|whats\w*) de)\b`, DINHEIRO)),
    forte('R-ACESSO-REMOTO', 'FALSE_BANK', 'Pede para instalar programa de acesso remoto',
      semNegacao(R`\b(anydesk|teamviewer|rustdesk|quicksupport|airdroid|ammyy|supremo remote|acesso remoto)\b`)),
    forte('R-TAXA-ANTECIPADA', 'FALSE_PRIZE_OR_DEBT', 'Promete prêmio, crédito, vaga ou benefício mas cobra uma taxa antes',
      todos(R`\b(premi\w*|sortead\w*|contemplad\w*|ganhou|ganhador\w*|emprestimo (aprovado|liberado|pre-aprovado)|credito (aprovado|liberado|pre-aprovado)|consignado|vaga|fgts|restituicao|indenizacao|heranca|saque liberado)\b`,
        R`\b(taxa|tarifa|deposito inicial|valor de liberacao|liberacao|antecipad\w*|seguro do emprestimo|custas)\b.{0,50}${DINHEIRO}|${DINHEIRO}.{0,50}\b(taxa|tarifa|deposito inicial|liberacao|antecipad\w*)\b`)),
    forte('R-PIX-ENGANO', 'OTHER', 'Diz que mandou Pix por engano e pede devolução',
      semNegacao(R`\b(pix|transferi\w*|depositei|mandei)\b.{0,40}\b(errad\w*|por engano|sem querer)\b.{0,80}\b(devolv\w*|estorn\w*|retorn\w*)\b`)),
    forte('R-SEGREDO-DINHEIRO', 'FALSE_RELATIVE', 'Pede dinheiro e pede segredo',
      todos(R`\b(nao (conta|fala|comenta|diz) (pra|para|a) ninguem|e segredo|so entre nos|fica entre nos|nao fala (pro|pra|com) (o |a )?(pai|mae|vo|meu|minha))\b`, DINHEIRO)),
    forte('R-BOLETO-TROCADO', 'FALSE_PRIZE_OR_DEBT', 'Diz que o boleto anterior foi cancelado e manda outro',
      re(R`\b(boleto|fatura|cobranca)\b.{0,30}\b(anterior|antig\w*)\b.{0,40}\b(cancelad\w*|invalid\w*|nao (vale|e mais valid\w*)|substituid\w*|errad\w*)\b`)),
    forte('R-DADOS-CARTAO', 'FALSE_BANK', 'Pede número completo, validade ou código de segurança do cartão',
      semNegacao(R`\b(informe|inform\w*|digit\w*|confirm\w*|${PEDIDO})\b.{0,40}\b(cvv|codigo de seguranca do cartao|numero (completo )?do (seu )?cartao|validade do (seu )?cartao|dados do (seu )?cartao)\b`)),
    forte('R-SITE-FALSO', 'PHISHING_LINK', 'Link para um site que imita banco, governo ou loja conhecida',
      (n, original) => hosts(original).some(h => avaliarDominio(h) === 'IMITACAO')),

    fraca('F-LINK', 'PHISHING_LINK', 'Tem link', re(R`\[link:`)),
    fraca('F-NUMERO-NOVO', 'FALSE_RELATIVE', 'Fala de número ou celular novo',
      re(R`\b(mudei de numero|troquei de numero|numero novo|novo numero|contato novo|salva (esse|meu) (numero|contato)|perdi (o|meu) celular|celular (quebrou|caiu)|roubaram meu celular|celular foi roubado|whats\w* novo)\b`)),
    fraca('F-CODIGO', 'VERIFICATION_CODE', 'Fala de código de verificação', re(R`\b(seu codigo|codigo de (verificacao|seguranca|acesso|confirmacao))\b`)),
    fraca('F-VALOR-PENDENTE', 'FALSE_PRIZE_OR_DEBT', 'Cobra um valor sem dizer de onde vem',
      re(R`\b(pendente o valor|valor pendente|valor em aberto|pode acertar|acertar o valor|debito pendente|divida (em aberto|ativa))\b`)),
    fraca('F-DADOS', 'FALSE_BANK', 'Pede para confirmar ou atualizar dados',
      re(R`\b(confirme seus dados|atualize seus dados|confirmar seus dados|atualizacao cadastral|regularize|regularizar|cadastro (vencido|desatualizado|pendente)|revalid\w*)\b`)),
    fraca('F-CPF', 'FALSE_BANK', 'Pede CPF', re(R`\b(informe|envie|mande|confirme|digite|responda)\w*\b.{0,20}\b(seu )?cpf\b`)),
    fraca('F-BLOQUEIO', 'FALSE_BANK', 'Ameaça bloquear ou suspender conta, cartão ou benefício',
      re(R`\b(bloquead\w*|bloqueio|suspens\w*|cancelad\w*|desativad\w*|restric\w*)\b.{0,40}\b(conta|cartao|cpf|beneficio|whats\w*|linha|chip|cadastro)\b`)),
    fraca('F-PREMIO', 'FALSE_PRIZE_OR_DEBT', 'Fala de prêmio, sorteio ou dinheiro a receber',
      re(R`\b(premi\w*|sortead\w*|contemplad\w*|ganhou|resgat\w*|saque (imediato|liberado)|valor a receber|restituicao|indenizacao)\b`)),
    fraca('F-ENTREGA-TAXA', 'FALSE_DELIVERY', 'Encomenda retida ou taxa de entrega',
      re(R`\b(encomenda|pacote|entrega|objeto|remessa)\b.{0,50}\b(retid\w*|taxa|tarifa|pendente|bloquead\w*|aguardando pagamento)\b`)),
    fraca('F-INVESTIMENTO', 'FAKE_INVESTMENT', 'Promete lucro ou renda fácil',
      re(R`\b(lucro garantido|renda extra|rendimento garantido|ganhe (ate )?\[valor]|ganhos? diarios?|retorno garantido|investimento (seguro|garantido)|cripto\w*|bitcoin)\b`)),
    fraca('F-QR-CODE', 'PHISHING_LINK', 'Pede para escanear QR code', re(R`\b(qr ?code|escaneie|escanear)\b`)),
    fraca('F-CANAL-PARALELO', 'OTHER', 'Pede para continuar a conversa por outro número ou app',
      re(R`\b(chama (no|neste|nesse)|fala comigo (no|neste|nesse)|continu\w* (pelo|no|por)|me add|adiciona (esse|este) numero|outro numero|atendente vai (te )?(ligar|chamar))\b`)),
    fraca('F-AJUDA-URGENTE', 'FALSE_RELATIVE', 'Pede ajuda urgente ou com pressa',
      re(R`\b(me ajuda|preciso de (um|uma) (ajuda|favor)|consegue me ajudar|pode me ajudar)\b.{0,60}\b(urgente|agora|hoje|rapido|logo)\b`)),
    fraca('F-APP-INSTALAR', 'FALSE_BANK', 'Pede para instalar aplicativo', re(R`\b(instal\w*|baix\w*)\b.{0,30}\b(app|aplicativo|programa)\b`)),
  ];

  function regras(textoAnonimizado, sinais = []) {
    const n = normalize(textoAnonimizado);
    const porSinal = Object.keys(SINAIS).filter(s => sinais.includes(s)).map(s => SINAIS[s]);
    const vistos = new Set();
    return porSinal.concat(REGRAS.concat(EXTRAS.regras).filter(r => r.f(n, textoAnonimizado)))
      .filter(r => !vistos.has(r.id) && vistos.add(r.id))
      .map(({id, forca, tipo, motivo}) => ({id, forca, tipo, motivo}));
  }

  // ---------- RegrasRemotas ----------
  // Regras e marcas baixadas da API (GET /v1/rules). Só somam: ID de regra do app é ignorado e não há site oficial novo.
  const EXTRAS = {regras: [], marcas: new Set(), marcasLongas: []};
  const ID = /^(R|F)-[A-Z0-9-]+$/, MARCA = /^[a-z0-9]{3,30}$/;

  function regraExtra(r) {
    try {
      if (!ID.test(r.id) || !['FORTE', 'FRACA'].includes(r.forca) || !r.padroes.length || r.padroes.some(p => p.length > 1000)) return null;
      const um = () => { if (r.padroes.length !== 1) throw new Error('um padrão só'); return r.padroes[0]; };
      const f = r.modo === 'padrao' ? re(um()) : r.modo === 'semNegacao' ? semNegacao(um()) : r.modo === 'todos' ? todos(...r.padroes) : null;
      return f && {id: r.id, forca: r.forca, tipo: r.tipo, motivo: r.motivo, f};
    } catch (e) { return null; }
  }

  function carregarExtras(a) {
    if (!a || typeof a !== 'object') return false;
    const doApp = new Set(REGRAS.map(r => r.id)), vistos = new Set();
    EXTRAS.regras = (a.regras || []).slice(0, 200)
      .filter(r => r && !doApp.has(r.id) && !vistos.has(r.id) && vistos.add(r.id)).map(regraExtra).filter(Boolean);
    EXTRAS.marcas = new Set((a.marcas || []).filter(m => MARCA.test(m)));
    EXTRAS.marcasLongas = (a.marcasLongas || []).filter(m => MARCA.test(m));
    return true;
  }

  // ---------- DecisionPolicy ----------
  function faixa(risco, limiar, limiarAlerta) {
    if (risco == null || Number.isNaN(risco)) return 'INCERTO';
    if (limiarAlerta != null && risco >= limiarAlerta) return 'GOLPE';
    return risco < limiar ? 'SEGURO' : 'INCERTO';
  }

  function decidir(acertos, ia, ficaLigado) {
    const forte = acertos.some(a => a.forca === 'FORTE');
    if (forte && ia === 'GOLPE') return 'ALERTA_E_NUVEM';
    if (!acertos.length && ia === 'SEGURO' && ficaLigado) return 'FICA';
    return 'NUVEM';
  }

  /** Tudo o que o celular faz com uma mensagem já anonimizada. Erro no filtro = incerto = nuvem. */
  function analisar(f, texto, sinais, ficaLigado) {
    const acertos = regras(texto, sinais);
    let risco = null;
    try { risco = f ? f.risco(texto) : null; } catch { risco = null; }
    const ia = f ? faixa(risco, f.limiar, f.limiarAlerta) : 'INCERTO';
    const acao = decidir(acertos, ia, ficaLigado);
    return {acao, ia, risco, regras: acertos, fortes: acertos.filter(a => a.forca === 'FORTE')};
  }

  const api = {normalize, features, sigmoid, filtro, registravel, avaliarDominio, distancia, regras, faixa, decidir, analisar, REGRAS, EXTRAS, carregarExtras};
  if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.SinaLocal = api;
})(this);
