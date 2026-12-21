// node --test docs/demo/sina-local.test.js  (mesmos casos de ScamRulesTest.kt, DomainCheckTest.kt e DecisionPolicyTest.kt)
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const L = require('./sina-local.js');

// O anonimizador da demo troca links por [LINK:host] antes das regras; aqui os textos já vêm assim.
const casos = [
  ['R-CONTA-SEGURA', 'Aqui é do Itaú, detectamos fraude. Transfira seu saldo para a conta segura temporária agora.', 'Itaú: nunca pedimos para transferir dinheiro para conta segura. Desconfie.'],
  ['R-CARTAO-RETIRADA', 'Seu cartão foi clonado. Um motoboy vai buscar o cartão antigo na sua casa hoje.', 'Seu cartão novo será entregue pelos Correios em até 7 dias úteis.'],
  ['R-SENHA', 'Central Bradesco: para cancelar a compra, informe sua senha do cartão por aqui.', 'Bradesco: nunca informe sua senha a ninguém, nem a funcionários do banco.'],
  ['R-REPASSAR-CODIGO', 'Oi, te mandei um código por engano, me passa o código que chegou aí por favor', 'Seu código de verificação é [CODIGO]. Não compartilhe com ninguém.'],
  ['R-NUMERO-NOVO-DINHEIRO', 'Oi mãe, troquei de número. Consegue fazer um Pix de [VALOR] pra mim hoje?', 'Oi mãe, troquei de número, salva esse aqui. Beijo, chego domingo.'],
  ['R-ACESSO-REMOTO', 'Para proteger sua conta instale o AnyDesk e me passe o número que aparecer.', 'Lembrete do banco: nunca instale AnyDesk a pedido de quem liga dizendo ser do banco.'],
  ['R-TAXA-ANTECIPADA', 'Parabéns, você foi sorteado! Para liberar o prêmio pague a taxa de [VALOR] via Pix.', 'Correios: objeto aguardando pagamento do imposto de importação no app oficial.'],
  ['R-PIX-ENGANO', 'Oi, fiz um pix errado pra você de [VALOR], pode devolver nessa chave?', 'Mandei o pix do almoço, confere aí se chegou'],
  ['R-SEGREDO-DINHEIRO', 'Vó, não conta pra ninguém, mas preciso de [VALOR] no pix hoje', 'Vó, não conta pra ninguém, é surpresa a festa do pai no sábado!'],
  ['R-BOLETO-TROCADO', 'Prezado cliente, o boleto anterior foi cancelado. Pague este novo boleto até amanhã.', 'O boleto do condomínio de dezembro já está disponível no app da administradora.'],
  ['R-DADOS-CARTAO', 'Para estornar a compra, me envie o número do cartão e o CVV.', 'Sua fatura do cartão fecha dia 10. Acompanhe no aplicativo.'],
  ['R-SITE-FALSO', 'Bradesco: sua conta será bloqueada. Regularize em [LINK:bradesco-seguranca.com]', 'Bradesco: confira suas tarifas em [LINK:banco.bradesco.com.br]'],
];
const fortes = t => L.regras(t).filter(r => r.forca === 'FORTE').map(r => r.id);

test('cada regra forte dispara no golpe e não na mensagem legítima', () => {
  for (const [id, golpe, legitima] of casos) {
    assert.ok(fortes(golpe).includes(id), `${id} deveria disparar em: ${golpe}`);
    assert.ok(!fortes(legitima).includes(id), `${id} não deveria disparar em: ${legitima}`);
  }
  assert.deepStrictEqual(new Set(L.REGRAS.filter(r => r.forca === 'FORTE').map(r => r.id)), new Set(casos.map(c => c[0])));
});

test('domínios', () => {
  for (const h of ['banco.bradesco.com.br', 'www.caixa.gov.br', 'servicos.receita.fazenda.gov.br', 'nubank.com.br']) assert.strictEqual(L.avaliarDominio(h), 'OFICIAL', h);
  for (const h of ['bradesco-seguranca.com', 'bradesco.com.br.atualiza.xyz', 'c0rreios.com', 'gov-br.online', 'itau-br.net', 'nubank.vercel.app', 'xn--itu-xla.com']) assert.strictEqual(L.avaliarDominio(h), 'IMITACAO', h);
  for (const h of ['caixadeferramentas.com.br', 'receitasdavovo.com.br', 'correio-do-povo.com.br', 'minhaloja.github.io']) assert.strictEqual(L.avaliarDominio(h), 'DESCONHECIDO', h);
});

test('política de decisão', () => {
  const forte = [{id: 'R-CONTA-SEGURA', forca: 'FORTE'}], fraca = [{id: 'F-LINK', forca: 'FRACA'}];
  assert.strictEqual(L.decidir(forte, 'GOLPE', true), 'ALERTA_E_NUVEM');
  assert.strictEqual(L.decidir(forte, 'SEGURO', true), 'NUVEM');
  assert.strictEqual(L.decidir([], 'GOLPE', true), 'NUVEM');
  assert.strictEqual(L.decidir(fraca, 'SEGURO', true), 'NUVEM');
  assert.strictEqual(L.decidir([], 'SEGURO', true), 'FICA');
  assert.strictEqual(L.decidir([], 'SEGURO', false), 'NUVEM');
  assert.strictEqual(L.faixa(0.99, 0.03, null), 'INCERTO');
  assert.strictEqual(L.faixa(null, 0.03, 0.8), 'INCERTO');
});

test('regras baixadas só somam (mesmos casos de RegrasRemotasTest.kt)', () => {
  assert.ok(L.carregarExtras({regras: [
    {id: 'R-GOLPE-NOVO', forca: 'FORTE', tipo: 'FALSE_BANK', motivo: 'Teste', modo: 'semNegacao', padroes: [String.raw`\bcartao de ouro\b`]},
    {id: 'F-OUTRO', forca: 'FRACA', tipo: 'OTHER', motivo: 'Teste', modo: 'todos', padroes: [String.raw`\bvaca\b`, String.raw`\bamarela\b`]},
    {id: 'R-CONTA-SEGURA', forca: 'FRACA', tipo: 'OTHER', motivo: 'Troca', modo: 'padrao', padroes: ['nunca casa isto']},
    {id: 'R-QUEBRADA', forca: 'FORTE', tipo: 'OTHER', motivo: 'x', modo: 'padrao', padroes: ['(sem fechar']},
    {id: 'R-MODO', forca: 'FORTE', tipo: 'OTHER', motivo: 'x', modo: 'outro', padroes: ['a']},
  ], marcas: ['bancoxpto', 'X Y'], marcasLongas: ['cooperbanco']}));
  const ids = t => L.regras(t).map(r => r.id);
  assert.deepStrictEqual(L.EXTRAS.regras.map(r => r.id), ['R-GOLPE-NOVO', 'F-OUTRO']);
  assert.ok(ids('Seu Cartão de Ouro foi liberado, confirme agora').includes('R-GOLPE-NOVO'));
  assert.ok(!ids('Nunca peça o cartao de ouro por mensagem').includes('R-GOLPE-NOVO'));
  assert.ok(ids('a vaca amarela').includes('F-OUTRO'));
  assert.strictEqual(L.regras('Transfira seu saldo para a conta segura agora').find(r => r.id === 'R-CONTA-SEGURA').forca, 'FORTE');
  assert.strictEqual(L.avaliarDominio('bancoxpto-seguro.com'), 'IMITACAO');
  assert.strictEqual(L.avaliarDominio('cooperbancco.net'), 'IMITACAO');
  assert.strictEqual(L.avaliarDominio('banco.bradesco.com.br'), 'OFICIAL');
  assert.ok(!L.carregarExtras(null));
  L.carregarExtras({});
  assert.strictEqual(L.avaliarDominio('bancoxpto-seguro.com'), 'DESCONHECIDO');
});

test('o modelo da demo é o mesmo do APK', () => {
  const apk = path.join(__dirname, '../../app/app/src/main/assets/filter-model.json');
  if (!fs.existsSync(apk)) return;
  assert.strictEqual(fs.readFileSync(path.join(__dirname, 'filter-model.json'), 'utf8'), fs.readFileSync(apk, 'utf8'));
});

test('a cópia em site/demo é igual à demo', () => {
  for (const f of ['index.html', 'sina-local.js', 'filter-model.json', 'apple-touch-icon.png']) {
    const copia = path.join(__dirname, '../../site/demo', f);
    if (!fs.existsSync(copia)) continue;
    assert.ok(fs.readFileSync(copia).equals(fs.readFileSync(path.join(__dirname, f))), `site/demo/${f} desatualizado: copie de docs/demo`);
  }
});
