//! Runs the code of a plugin. It receives a text and answers another: there is no network, files,
//! database nor clock it can ask for, and it is cut off if it takes too much time or memory.

use keel_domain::plugins::quotes::Question;
use wasmi::{
    Config, EnforcedLimits, Engine, Linker, Module, Store, StoreLimits, StoreLimitsBuilder,
};

const MEMORY: usize = 64 * 1024 * 1024;
/// Instructions, more or less. A statement with 2,000 rows takes less than a tenth.
const FUEL: u64 = 2_000_000_000;
const MAX_ANSWER: usize = 16 * 1024 * 1024;

const ALLOC: &str = "keel_alloc";
/// What each kind of plugin answers.
pub const READ_STATEMENT: &str = "keel_read_statement";
pub const READ_INVESTMENTS: &str = "keel_read_investments";
pub const PRICE_REQUEST: &str = "keel_price_request";
pub const READ_PRICES: &str = "keel_read_prices";

pub struct Sandbox {
    engine: Engine,
    module: Module,
}

/// Why it does not open.
#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error)]
pub enum Refused {
    #[error("the code is not valid WebAssembly: {0}")]
    Invalid(String),
    #[error("it asks for something from outside: {0}")]
    AsksFor(String),
    #[error("it does not export `{0}`")]
    Missing(&'static str),
}

impl Sandbox {
    /// `needs` is what its card says it knows how to do.
    pub fn open(code: &[u8], needs: &[&'static str]) -> Result<Self, Refused> {
        let mut config = Config::default();
        config
            .consume_fuel(true)
            .allow_start_fn(false)
            .ignore_custom_sections(true)
            .enforced_limits(EnforcedLimits::strict());
        let engine = Engine::new(&config);
        let module = Module::new(&engine, code).map_err(|e| Refused::Invalid(e.to_string()))?;
        if let Some(i) = module.imports().next() {
            return Err(Refused::AsksFor(format!("{}.{}", i.module(), i.name())));
        }
        let sandbox = Self { engine, module };
        let (store, instance) = sandbox.start().map_err(|e| Refused::Invalid(e.to_string()))?;
        if instance.get_memory(&store, "memory").is_none() {
            return Err(Refused::Missing("memory"));
        }
        if instance.get_typed_func::<u32, u32>(&store, ALLOC).is_err() {
            return Err(Refused::Missing(ALLOC));
        }
        let has = |name| instance.get_typed_func::<(u32, u32), u64>(&store, name).is_ok();
        match needs.iter().find(|name| !has(name)) {
            Some(name) => Err(Refused::Missing(name)),
            None => Ok(sandbox),
        }
    }

    /// Everything from the start each time: a plugin remembers nothing from one file to the next.
    fn start(&self) -> Result<(Store<StoreLimits>, wasmi::Instance), wasmi::Error> {
        let limits = StoreLimitsBuilder::new()
            .memory_size(MEMORY)
            .memories(1)
            .tables(1)
            .instances(1)
            .trap_on_grow_failure(true)
            .build();
        let mut store = Store::new(&self.engine, limits);
        store.limiter(|limits| limits);
        store.set_fuel(FUEL)?;
        let instance = Linker::new(&self.engine).instantiate_and_start(&mut store, &self.module)?;
        Ok((store, instance))
    }

    /// The text goes in with a line in each row. What comes out is still to be checked.
    pub fn read_statement(&self, lines: &[String]) -> Result<Vec<u8>, String> {
        self.read(READ_STATEMENT, lines)
    }

    pub fn read_investments(&self, lines: &[String]) -> Result<Vec<u8>, String> {
        self.read(READ_INVESTMENTS, lines)
    }

    pub fn price_request(&self, q: &Question) -> Result<Vec<u8>, String> {
        let question = serde_json::to_vec(q).map_err(|e| e.to_string())?;
        self.call(PRICE_REQUEST, &question).map_err(|e| e.to_string())
    }

    /// The question goes in the first line, and after it what the site answered, as it came.
    pub fn read_prices(&self, q: &Question, body: &[u8]) -> Result<Vec<u8>, String> {
        let mut input = serde_json::to_vec(q).map_err(|e| e.to_string())?;
        input.push(b'\n');
        input.extend_from_slice(body);
        self.call(READ_PRICES, &input).map_err(|e| e.to_string())
    }

    fn read(&self, name: &str, lines: &[String]) -> Result<Vec<u8>, String> {
        let text = lines.iter().map(|l| l.replace(['\n', '\r'], " ")).collect::<Vec<_>>();
        self.call(name, text.join("\n").as_bytes()).map_err(|e| e.to_string())
    }

    fn call(&self, name: &str, input: &[u8]) -> Result<Vec<u8>, wasmi::Error> {
        let (mut store, instance) = self.start()?;
        let memory = instance
            .get_memory(&store, "memory")
            .ok_or_else(|| wasmi::Error::new("it has no memory"))?;
        let too_large = |_| wasmi::Error::new("the text is too large");
        let length = u32::try_from(input.len()).map_err(too_large)?;
        let alloc = instance.get_typed_func::<u32, u32>(&store, ALLOC)?;
        let start = alloc.call(&mut store, length)?;
        memory.write(&mut store, start as usize, input).map_err(outside)?;
        let read = instance.get_typed_func::<(u32, u32), u64>(&store, name)?;
        let answer = read.call(&mut store, (start, length))?;
        // The place in the upper half and the length in the lower one.
        let (place, length) = ((answer >> 32) as usize, (answer & 0xffff_ffff) as usize);
        if length > MAX_ANSWER {
            return Err(wasmi::Error::new("the answer is too large"));
        }
        let mut bytes = vec![0; length];
        memory.read(&store, place, &mut bytes).map_err(outside)?;
        Ok(bytes)
    }
}

fn outside(_: impl std::fmt::Display) -> wasmi::Error {
    wasmi::Error::new("it points outside its memory")
}

impl From<Refused> for String {
    fn from(r: Refused) -> Self {
        r.to_string()
    }
}

#[cfg(test)]
mod tests;
