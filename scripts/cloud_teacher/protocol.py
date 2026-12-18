"""Bounded structured advice and reviewed token-price accounting; no provider calls."""
from dataclasses import dataclass
import json

LEGACY_MODELS = frozenset({'gpt-5-mini', 'gpt-5-mini-2025-08-07'})
LUNA_MODEL = 'gpt-6-luna'
LUNA_CONTEXT = 1_050_000
LUNA_SHORT_CONTEXT = 272_000
# Standard US micro-USD per million tokens. Luna prompts disable cache use and writes.
LUNA_RATES = (100_000, 500_000)
# Retain the reviewed conservative long-output bound (published rates have varied).
LUNA_LONG_RATES = (200_000, 1_000_000)
LEGACY_RATES = (250_000, 2_000_000)
PATTERNS = ('GUILT','GASLIGHTING','EMOTIONAL_PRESSURE','REPEATED_DEMAND','BLAME_SHIFTING',
            'PASSIVE_AGGRESSION','COERCION','BOUNDARY_PRESSURE','THREAT','INSULT','REPEATED_CONTACT')
LESSON_SCHEMA = {
    'type':'object','additionalProperties':False,
    'properties':{
        'assessment':{'type':'string','enum':['LOW_RISK','UPSETTING','UNCERTAIN']},
        'patterns':{'type':'array','items':{'type':'string','enum':list(PATTERNS)}},
        'uncertainty':{'type':'string','enum':['LOW','MEDIUM','HIGH']},
        'summary':{'type':'string'},
    },
    'required':['assessment','patterns','uncertainty','summary'],
}


@dataclass(frozen=True, repr=False)
class AnalysisResult:
    lesson: dict
    usage_cost_micro_usd: int | None
    pricing_unverified: bool = False

    @property
    def advice(self):
        return self.lesson['summary']

    def __repr__(self):
        return 'AnalysisResult(redacted)'


def parse_lesson(text):
    value = json.loads(text)
    if (not isinstance(value,dict) or set(value) != set(LESSON_SCHEMA['required']) or
        value['assessment'] not in ('LOW_RISK','UPSETTING','UNCERTAIN') or
        value['uncertainty'] not in ('LOW','MEDIUM','HIGH') or
        not isinstance(value['patterns'],list) or len(value['patterns']) > len(PATTERNS) or
        any(not isinstance(x,str) or x not in PATTERNS for x in value['patterns']) or
        len(set(value['patterns'])) != len(value['patterns']) or
        not isinstance(value['summary'],str) or not 1 <= len(value['summary'].strip()) <= 1000 or
        any(ord(x)<32 and x not in '\n\t' for x in value['summary'])):
        raise ValueError('Invalid structured advisory')
    return {**value,'summary':value['summary'].strip()}


def usage_cost(result, model, max_output_tokens):
    """Reviewed standard text rates; reasoning is a SUBSET of output, not extra.

    Return None for missing/unpriced usage: retain the entire reservation instead
    of inventing a refund or claiming an invoice/provider-credit balance.
    """
    try:
        if not response_pricing_verified(result, model):
            return None
        usage = result['usage']
        incoming, outgoing, total = (usage[x] for x in ('input_tokens','output_tokens','total_tokens'))
        cached = usage['input_tokens_details']['cached_tokens']
        cache_writes = usage['input_tokens_details'].get('cache_write_tokens',0)
        reasoning = usage['output_tokens_details']['reasoning_tokens']
        max_input_tokens = LUNA_CONTEXT if model == LUNA_MODEL else 400_000
        if (any(type(x) is not int or x<0 for x in (incoming,outgoing,total,cached,cache_writes,reasoning)) or
            not 0 < incoming <= max_input_tokens or not 0 < outgoing <= max_output_tokens or
            cached > incoming or reasoning > outgoing or total != incoming + outgoing or cache_writes != 0):
            return None
        if model == LUNA_MODEL:
            input_rate, output_rate = LUNA_RATES if incoming <= LUNA_SHORT_CONTEXT else LUNA_LONG_RATES
            return token_cost(incoming, 0, outgoing, input_rate, output_rate)
        return token_cost(incoming, cached, outgoing, *LEGACY_RATES)
    except (KeyError,TypeError,AttributeError):
        return None


def token_cost(incoming, cached, outgoing, input_rate, output_rate):
    # Cached legacy input is 10% of the uncached rate; round up once.
    return ((incoming - cached) * input_rate + cached * (input_rate // 10) +
            outgoing * output_rate + 999_999) // 1_000_000


def zero_hosted_tool_usage(value):
    """Recognize only the documented zero-count Responses tool usage envelope."""
    if value is None or value == {}:
        return True
    def zeros(obj, keys):
        return (isinstance(obj, dict) and set(obj) == set(keys)
                and all(type(v) is int and v == 0 for v in obj.values()))
    if not isinstance(value, dict) or set(value) != {'image_gen', 'web_search'}:
        return False
    image = value['image_gen']
    required = {'input_tokens', 'output_tokens', 'total_tokens', 'input_tokens_details'}
    optional = {'cached_tokens', 'cached_tokens_details', 'output_tokens_details'}
    if not isinstance(image, dict) or not required <= set(image) <= required | optional:
        return False
    if not zeros({k:image[k] for k in ('input_tokens','output_tokens','total_tokens')},
                 ('input_tokens','output_tokens','total_tokens')):
        return False
    if not zeros(image['input_tokens_details'], ('image_tokens','text_tokens')):
        return False
    if 'cached_tokens' in image and (type(image['cached_tokens']) is not int or image['cached_tokens'] != 0):
        return False
    for key, fields in (('cached_tokens_details', ('cached_image_tokens','cached_text_tokens')),
                        ('output_tokens_details', ('image_tokens','text_tokens'))):
        if key in image and not zeros(image[key], fields):
            return False
    return zeros(value['web_search'], ('num_requests',))


def response_pricing_verified(result, model):
    try:
        returned_model = result.get('model')
        expected = returned_model == LUNA_MODEL if model == LUNA_MODEL else (
            model in LEGACY_MODELS and returned_model in LEGACY_MODELS)
        if not expected or result.get('service_tier') != 'default':
            return False
        if model == LUNA_MODEL:
            if not zero_hosted_tool_usage(result.get('tool_usage')) or result.get('tools') not in (None, []):
                return False
            if any(not isinstance(item, dict) or item.get('type') not in ('reasoning','message')
                   for item in result.get('output', [])):
                return False
        elif result.get('tool_usage') not in (None, {}):
            return False
        usage = result.get('usage')
        if usage is None:
            return True  # Missing usage retains the whole reservation.
        details = usage.get('input_tokens_details', {})
        if model == LUNA_MODEL:
            return all(type(details.get(key)) is int and details[key] == 0
                       for key in ('cached_tokens', 'cache_write_tokens'))
        return details.get('cache_write_tokens', 0) == 0
    except (TypeError, AttributeError):
        return False
